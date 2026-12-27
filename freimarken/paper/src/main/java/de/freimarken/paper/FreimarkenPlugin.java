package de.freimarken.paper;

import de.freimarken.daten.Datenbank;
import de.freimarken.daten.Datenbankzug;
import de.freimarken.daten.MariaAbholfach;
import de.freimarken.daten.MariaAnmeldungen;
import de.freimarken.daten.MariaSpielernamen;
import de.freimarken.daten.MariaVerknuepfungen;
import de.freimarken.daten.MariaFreischaltungen;
import de.freimarken.daten.MariaKosmetik;
import de.freimarken.daten.MariaRundgang;
import de.freimarken.daten.MariaFunde;
import de.freimarken.daten.MariaJagd;
import de.freimarken.daten.MariaRennen;
import de.freimarken.daten.MariaBerufe;
import de.freimarken.daten.Kassentabellen;
import de.freimarken.daten.MariaRaenge;
import de.freimarken.daten.MariaTeam;
import de.freimarken.daten.MariaMeldungen;
import de.freimarken.daten.MariaStrafen;
import de.freimarken.daten.MariaBlockbuch;
import de.freimarken.daten.MariaBonus;
import de.freimarken.daten.MariaLose;
import de.freimarken.daten.MariaBericht;
import de.freimarken.daten.MariaChronik;
import de.freimarken.daten.MariaTermine;
import de.freimarken.daten.MariaWettbewerb;
import de.freimarken.daten.MariaGrundstuecke;
import de.freimarken.daten.MariaKasse;
import de.freimarken.daten.MariaLager;
import de.freimarken.daten.MariaMiete;
import de.freimarken.daten.MariaShops;
import de.freimarken.daten.MariaSpielzeit;
import de.freimarken.daten.MariaTruhe;
import de.freimarken.daten.MariaWolken;
import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Anmeldeablage;
import de.freimarken.kern.Anmeldung;
import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsablage;
import de.freimarken.kern.Fundablage;
import de.freimarken.kern.Jagdablage;
import de.freimarken.kern.Jagdbuch;
import de.freimarken.kern.Fundbuch;
import de.freimarken.kern.SpeicherFunde;
import de.freimarken.kern.SpeicherJagd;
import de.freimarken.kern.Regattabuch;
import de.freimarken.kern.Rennablage;
import de.freimarken.kern.Rennbuch;
import de.freimarken.kern.SpeicherRennen;
import de.freimarken.kern.Richtung;
import de.freimarken.kern.Rundgangsverzeichnis;
import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Berufsablage;
import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Berufswerte;
import de.freimarken.kern.Bautenverzeichnis;
import de.freimarken.kern.Berichtsablage;
import de.freimarken.kern.BesitzLager;
import de.freimarken.kern.Chronikablage;
import de.freimarken.kern.Besitzbuch;
import de.freimarken.kern.Einheit;
import de.freimarken.kern.Blockbuchablage;
import de.freimarken.kern.Blockbuchwerte;
import de.freimarken.kern.Aufgabenbuch;
import de.freimarken.kern.Biombuch;
import de.freimarken.kern.Blockmarken;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Bonusablage;
import de.freimarken.kern.Losablage;
import de.freimarken.kern.Lotteriebuch;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Terminbuch;
import de.freimarken.kern.Wettbewerbsablage;
import de.freimarken.kern.Wettbewerbsbuch;
import de.freimarken.kern.Bundankauf;
import de.freimarken.kern.Chunkfeld;
import de.freimarken.kern.Dorfwerte;
import de.freimarken.kern.Farmentstehwerte;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Grenzregel;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Inselbuch;
import de.freimarken.kern.Inselgrenze;
import de.freimarken.kern.Inselplan;
import de.freimarken.kern.Handelsart;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Ladeneinheit;
import de.freimarken.kern.Ladenverzeichnis;
import de.freimarken.kern.Muenzhaus;
import de.freimarken.kern.Muenzwerte;
import de.freimarken.kern.Messwerte;
import de.freimarken.kern.Mietablage;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Pflanzenwerte;
import de.freimarken.kern.Punktebuch;
import de.freimarken.kern.Preisstaffel;
import de.freimarken.kern.Platzhalterbau;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rasterplan;
import de.freimarken.kern.Rasterwahl;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.Rangablage;
import de.freimarken.kern.Rangschau;
import de.freimarken.kern.SpeicherBerufe;
import de.freimarken.kern.SpeicherBlockbuch;
import de.freimarken.kern.SpeicherAnmeldungen;
import de.freimarken.kern.Namensablage;
import de.freimarken.kern.SpeicherSpielernamen;
import de.freimarken.kern.SpeicherVerknuepfungen;
import de.freimarken.kern.Verknuepfablage;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.SpeicherFreischaltungen;
import de.freimarken.kern.Kosmetikablage;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.Verknuepfung;
import de.freimarken.kern.Codegeheimnis;
import de.freimarken.kern.SpeicherRundgang;
import de.freimarken.kern.SpeicherRaenge;
import de.freimarken.kern.SpeicherTeam;
import de.freimarken.kern.SpeicherMeldungen;
import de.freimarken.kern.SpeicherStrafen;
import de.freimarken.kern.Meldeablage;
import de.freimarken.kern.Meldebuch;
import de.freimarken.kern.Einsichtsstand;
import de.freimarken.kern.Rueckweggrenzen;
import de.freimarken.kern.Strafablage;
import de.freimarken.kern.Strafbuch;
import de.freimarken.kern.Teamablage;
import de.freimarken.kern.Teambuch;
import de.freimarken.kern.SpeicherBonus;
import de.freimarken.kern.SpeicherLose;
import de.freimarken.kern.SpeicherWettbewerb;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.SpeicherMiete;
import de.freimarken.kern.SpeicherShops;
import de.freimarken.kern.SpeicherSpielzeit;
import de.freimarken.kern.SpeicherBericht;
import de.freimarken.kern.SpeicherChronik;
import de.freimarken.kern.SpeicherTermine;
import de.freimarken.kern.SpeicherTruhe;
import de.freimarken.kern.SpeicherWolken;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Spielzeitablage;
import de.freimarken.kern.Stadtfeldplan;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Stadtgrenze;
import de.freimarken.kern.Tagesgrenze;
import de.freimarken.kern.Truhenablage;
import de.freimarken.kern.Truhenverzeichnis;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wechselbuch;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wolkenbuch;
import de.freimarken.kern.Wolkengrenze;
import de.freimarken.kern.Wolkenplan;
import de.freimarken.kern.Zeitwerte;
import de.freimarken.kern.Zug;
import de.freimarken.kern.ZwischenspeicherBerufe;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import de.freimarken.kern.ZwischenspeicherShops;
import de.freimarken.kern.Zustaendigkeit;
import de.freimarken.kern.ZwischenspeicherWolken;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Level;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Einstiegspunkt des Freimarken-Plugins.
 *
 * <p>Stand: die Markstadt wird beim Start erzeugt oder geladen, und zwar IMMER mit dem
 * eigenen Generator. Das ist kein Schoenheitsfehler, sondern Pflicht: Ein Plugin-Generator
 * wird nicht in der Weltdatei gespeichert. Wuerde die Welt einmal ohne ihn geladen, schriebe
 * der Server beim naechsten neuen Chunk Vanille-Gelaende an den Parzellenrand - und das ist
 * ohne Ruecksicherung nicht mehr zu reparieren.
 *
 * <p>Zur Ablage gibt es zwei Zustaende und keinen dritten: Mit Datenbank laeuft alles, ohne
 * Datenbank laeuft es fluechtig und sagt das laut. Ist eine Datenbank eingetragen, antwortet
 * aber nicht, startet das Plugin NICHT. Ein Server, der Parzellen vergibt und beim Neustart
 * vergisst, waere schlimmer als einer, der gar nicht hochkommt.
 */
public final class FreimarkenPlugin extends JavaPlugin {

    /** Der Name, unter dem die Markstadt in der Weltenliste steht. */
    private static final String MARKSTADT = "markstadt";

    /**
     * Die Welt, in der die Tore stehen und ein neuer Spieler ankommt.
     *
     * <p>Rueckfall, wenn {@code reisen.ankunftswelt} fehlt. Plan Abschnitt 2:
     * „Hauptstadt (Welt mit Spawn) = Altfurt".
     */
    private static final String ANKUNFTSWELT_VORGABE = "altfurt";

    // [43d] Das Raster kommt aus welten.markstadt.raster bzw. dem Rasterstempel der Welt
    // (Rasterwahl) und wird EINMAL je Start in richteRasterEin gesetzt, vor dem Weltenbau.
    // Ein Neuladen fasst es nicht an - sonst wuerde der Generator mitten im Lauf umgebaut.
    private Rasterplan plan = Rasterplan.vorgabe();
    private MarkstadtGenerator generator = new MarkstadtGenerator(plan);
    private Rasterwahl.Wahl rasterwahl;
    private java.io.File rasterOrdnerVorher;
    private boolean rasterWeltWarDa;
    private boolean rasterStempelKaputt;
    private boolean rasterParzellenVergeben;
    /** [43d] Grund der Parzellensperre (Rasterwahl.nachDemLaden), sonst {@code null}. */
    private String parzellenSperre;

    /**
     * Der Generator der Freistaedte - Stadtfelder in der Leere [11.11.2026].
     *
     * <p>Ein Feld, kein neues Exemplar je Welt: Bukkit fragt den Generator aus mehreren
     * Faeden, und er hat keinen veraenderlichen Zustand. Zwei Exemplare waeren zwei
     * Rechnungen fuer dieselbe Welt.
     */
    private final StadtfelderGenerator stadtfelder =
            new StadtfelderGenerator(Stadtfeldplan.freistaedte());

    /**
     * Der Generator von Hafenwerder - gleiche Inseln in gleichem Abstand [18.11.2026].
     *
     * <p>Ein Feld wie beim Nachbarn darueber, und aus demselben Grund: Bukkit fragt den
     * Generator aus mehreren Faeden, und er hat keinen veraenderlichen Zustand. Zwei
     * Exemplare waeren zwei Rechnungen fuer dieselbe Welt.
     */
    private final InselnGenerator inseln =
            new InselnGenerator(Inselplan.hafenwerder());

    /**
     * Der Generator von Wolkenwerder - Leere mit einem einzigen Boden [18.11.2026].
     *
     * <p>Ein Feld wie bei den drei Nachbarn darueber, aus demselben Grund. Er erzeugt nur
     * das Ankunftsfeld; jede Startinsel setzt das Plugin, wenn jemand sie nimmt.
     */
    private final WolkenGenerator wolken =
            new WolkenGenerator(Wolkenplan.wolkenwerder());

    /**
     * Die EINE Wanduhr des Plugins.
     *
     * <p>Fest UTC, und die Zone kommt getrennt aus {@link Zeitwerte} - kein
     * {@code Clock.withZone}. Jede Stelle, die einen Zeitpunkt braucht, bekommt diese Uhr
     * gereicht; so steht in keiner Rechnung DIESES Moduls ein {@code Instant.now()}, und die
     * Rechnung ist ohne Server pruefbar.
     *
     * <p>Fuer das ganze Programm gilt der Satz NICHT, und das muss hier stehen, weil der
     * naechste Leser sonst nach einer zweiten Zeitquelle nicht sucht: {@code MariaLager}
     * liest die Systemuhr an zwei Stellen selbst - beim Anlegen einer Parzelle
     * (MariaLager.java:136) und beim Anlegen einer Gruppe (:359), beides fuer die Spalte
     * {@code erworben_am} - und ist von dieser Uhr nicht erreichbar. Wer einem Zeitfehler
     * nachgeht, etwa einer Parzelle mit einem Kaufdatum aus der Zukunft nach einer
     * Zeitkorrektur, muss dort ebenfalls nachsehen. Die beiden Stellen umzustellen ist ein
     * eigener Schritt und war nicht Teil C.
     */
    private final Clock uhr = Clock.systemUTC();

    private World markstadt;
    private Datenbank datenbank;
    private BesitzLager lager;
    private Kasse kasse;

    /**
     * Worin Stadt und Geld zusammen wechseln - entsteht mit den Ablagen, deren
     * Zwischenspeicher er nach einem Wurf leert.
     */
    private Zug zug;

    /**
     * Die Kasse der STAEDTE - eine zweite Kasse OHNE Startguthaben [Teil E1].
     *
     * <p>Zwei Kassen und nicht eine, und das ist der Kern der Sache: {@code guthaben}
     * gibt fuer ein unbekanntes Konto das Startguthaben zurueck, und jede Buchung legt
     * ein fehlendes Konto mit diesem Betrag an. Mit der Spielerkasse (ab Werk 50.000
     * Mark) haette die erste Gutschrift an eine Stadt ihr 50.000 Mark geschenkt - und
     * jede einzelne Buchung haette dabei richtig ausgesehen.
     *
     * <p>Mit Datenbank liegen beide Kassen auf DERSELBEN Tabelle; sie unterscheiden
     * sich nur darin, mit welchem Betrag sie ein neues Konto anlegen. Ohne Datenbank
     * sind es zwei getrennte Karten, und das ist kein Unterschied in der Sache: Eine
     * Stadtkennung und eine Spielerkennung sind nie dieselbe.
     *
     * <p>Dass hier wirklich eine Kasse ohne Startguthaben steht, prueft
     * {@link Stadtkasse} selbst - im Konstruktor, mit einer Frage, beim Start.
     */
    private Stadtkasse stadtkasse;

    /**
     * Die Kasse der GOLDMARK - die zweite Waehrung [Schritt 12 Teil E].
     *
     * <p>EIGENER TYP und nicht ein zweites Feld vom Typ {@link Kasse}: Zwei
     * Kassenfelder sehen an jeder Aufrufstelle gleich aus, und eines Tages buchte
     * jemand Mark in die Goldmark. Mit {@link Goldkasse} weist der Uebersetzer die
     * Verwechslung ab, bevor sie Geld bewegt.
     *
     * <p>Mit Datenbank liegt sie auf EIGENEN Tabellen ({@code goldkassen},
     * {@code goldbuchungen}) - anders als die Staedtekasse, die bewusst auf denen
     * der Spieler liegt. Der Grund ist die Waehrung: Zwei Waehrungen in einer
     * Tabelle addieren sich zu einem Stand, und die Summenprobe des Buchungsbuchs
     * wuerde ihn bestaetigen, obwohl er zwei Dinge zusammenwirft.
     *
     * <p>Startguthaben 0, und das ist keine Einstellung: Plan 8.1 nennt genau zwei
     * Quellen fuer Goldmark - Echtgeld und Tausch aus Mark. Dass hier wirklich eine
     * Kasse ohne Startguthaben steht, prueft {@link Goldkasse} selbst, im
     * Konstruktor, beim Start.
     *
     * <p><b>Zwei Verbraucher, eine Kasse:</b> die Wechselstube ({@code Wechselbuch},
     * Teil F) und das Muenzhaus ({@code Muenzhaus}, Teil G). Beide bekommen DIESES
     * Feld - zwei Goldkassen waeren zwei Konten in derselben Waehrung, und die Summe
     * waere auf keiner von beiden der Stand.
     */
    private Goldkasse goldkasse;
    private Spielzeitablage spielzeit;

    /**
     * Die Serien des Tagesbonus - ein Feld, weil der Takt und der Beitritt sie brauchen.
     *
     * <p>Hier liegt kein Geld: Ob heute schon gezahlt wurde, entscheidet das Buchungsbuch.
     * Siehe {@link de.freimarken.kern.Bonusablage}.
     */
    private Bonusablage bonusablage;

    /**
     * Wie viele Lose ein Spieler heute gezogen hat - die einzige Stelle, die es weiss.
     *
     * <p>Anders als beim Tagesbonus liegt hier GELD: Das erste Los am Tag ist gratis und
     * wird mit 0 Mark gebucht, aus dem Buchungsbuch ist die Zahl also nicht zu holen.
     * Siehe {@link de.freimarken.kern.Losablage}.
     */
    private Losablage losablage;

    /** Die Lotterie in Altfurt - sie haelt beide Kassen und die Losablage. */
    private Lotteriebuch lotteriebuch;

    /** {@code /lotterie} - haelt den Wuerfel, denn der gehoert nicht in den Kern. */
    private LotterieBefehle lotterieBefehle;

    /**
     * Anmeldungen und Punkte des Angelwettbewerbs.
     *
     * <p>Wie bei der Losablage liegt hier GELD: Aus den eingezahlten Startgeldern wird
     * der Topf gerechnet. Siehe {@link de.freimarken.kern.Wettbewerbsablage}.
     */
    private Wettbewerbsablage wettbewerbsablage;

    /** Der Angelwettbewerb - Fenster, Punkte, Abrechnung. */
    private Wettbewerbsbuch wettbewerbsbuch;

    /**
     * Die Wache, die Faenge zaehlt UND im Takt abrechnet.
     *
     * <p>Das Feld steht hier, weil die Spielzeitwache es als Mitfahrer braucht - und es
     * muss VOR {@code richteSpielzeitEin()} gesetzt sein. Ein null dort ist ERLAUBT, und
     * genau darum faellt ein vergessener Mitfahrer nicht auf: Er liefe nie, und kein
     * Wettbewerb wuerde je abgerechnet.
     */
    private Wettbewerbswache wettbewerbswache;

    /** {@code /wettbewerb} - Stand, Rangliste, anmelden. */
    private WettbewerbBefehle wettbewerbBefehle;

    private Terminablage terminablage;
    private Terminwache terminwache;
    private TerminBefehle terminBefehle;

    private Chronikablage chronikablage;
    private Chroniklauf chroniklauf;
    private Berichtsablage berichtsablage;
    private Berichtslauf berichtslauf;
    private Mietablage mietablage;

    /**
     * Das Abholfach [Teil C] - wo Ware wartet, die ihrem Besitzer nicht zugestellt
     * werden konnte.
     *
     * <p>Hier liegt BESITZ, und zwar der einzige dauerhafte dieses Plugins neben den
     * Parzellen. Was Plan 7.1 ueber ihn sagt, kennt keine Ausnahme: Er wird nie
     * geloescht.
     */
    private Abholablage abholablage;

    // BAHN-H44-FELDER (Auktion, H44b): Haus, Werte, Takt.
    /** Die einfache Auktion [12.12.2026, H44b] - null bis richteAuktionEin. */
    private volatile de.freimarken.kern.Auktionshaus auktionshaus;
    /** {@code auktionen:} - beim Start und bei jedem Neuladen. */
    private volatile de.freimarken.kern.Auktionswerte auktionswerte =
            de.freimarken.kern.Auktionswerte.VORGABE;
    /** Der Abrechnungstakt der Auktionen - jede Minute. */
    private org.bukkit.scheduler.BukkitTask auktionTakt;

    /**
     * Das Blockbuch - wer wann wo was getan hat.
     *
     * <p><b>KEIN Zwischenspeicher darum</b>, und das ist die Umkehrung des Falls
     * {@link ZwischenspeicherShops}: Dort ist die Frage "haengt hier ein Shop" ein heisser
     * LESEpfad bei jeder Explosion. Hier ist jede Tat ein SCHREIBzug und wird nur auf
     * Befehl gelesen - ein Zwischenspeicher haette nichts zu sparen und waere eine zweite
     * Wahrheit ueber ein Protokoll. Das Sammeln besorgt {@link Blockbuch}, und zwar vor
     * der Ablage, nicht darin.
     */
    private Blockbuchablage blockbuchablage;
    /** Das Truhenbuch - Behaelterinhalte, Teil des Blockbuchs [12.12.2026, G42]. */
    private de.freimarken.kern.Truhenbuchablage behaelterbuch;
    /**
     * Wer heute wie viel aus der Freien Truhe behalten hat.
     *
     * <p>KEIN Zwischenspeicher darueber, aus demselben Grund wie bei der Spielzeit:
     * Geschrieben wird AUFSCHLAGEND, und ein zwischengespeicherter aufschlagender
     * Schreibzug ist entweder verloren oder doppelt. Gelesen wird zweimal je Griff - beim
     * Oeffnen und beim Schliessen -, und das sind zwei Abfragen je Kistenbesuch, nicht je
     * Tick.
     */
    private Truhenablage truhenablage;

    /**
     * Die Kistenshops - als {@link ZwischenspeicherShops} und nicht als
     * {@code Shopablage}.
     *
     * <p><b>Der Typ ist hier die Sache selbst.</b> Dieses Feld muss {@code fuellen()}
     * koennen, und das steht nur am Zwischenspeicher. Haette es den Schnittstellentyp,
     * braeuchte der Start einen Abwaertstest - und ein vergessenes {@code fuellen()}
     * waere kein Baufehler, sondern ein Wurf beim ersten Blockklick: Der
     * Zwischenspeicher antwortet nicht "ich kenne keinen Shop", sondern wirft, solange er
     * ungefuellt ist. Das ist dort Absicht, denn "hier ist kein Shop" und "ich weiss es
     * noch nicht" sind verschiedene Dinge.
     */
    private ZwischenspeicherShops shopablage;

    /** Die Folge eines Besitzwechsels im Spiel [I42] - siehe {@link Shopfolge}. */
    private Shopfolge shopfolge;

    /** Der Shopabbau der Miete - auch fuer den Team-Weg /shop loesen [B43 Nacharbeit]. */
    private volatile Ladenshops ladenshopsTeam;

    /**
     * Die Bauschutzwache - als FELD, seit es Kistenshops gibt.
     *
     * <p>Vorher wurde sie unmittelbar angemeldet und nie wieder gebraucht. Jetzt braucht
     * {@link Shopzugriff} sie: Ob ein Spieler an einer Kistenstelle darf, entscheidet
     * DIESELBE Wache, die ueber jeden Blockklick entscheidet - eine zweite Rechtefrage
     * daneben liefe auseinander.
     *
     * <p>Sie entsteht in einem FRUEHEREN Startschritt als die Shops, und das ist der
     * ganze Grund fuer das Feld: Zwischen den beiden Schritten gibt es keine lokale
     * Variable, die beide sehen.
     */
    private Schutzwache schutzwache;

    /**
     * Der Handelszuhoerer - und damit die Handelstuer der {@link Schutzwache}.
     *
     * <p><b>Ein Feld und nicht ein Konstruktorwert</b>, und das ist eine
     * Notwendigkeit und keine Bequemlichkeit: Die Wache entsteht in
     * {@code richteSchutzEin}, der Shopklick erst in {@link #richteShopsEin} - denn
     * dessen {@code Shopzugriff} braucht die schon fertige Wache. Jeder von beiden
     * braucht also den anderen. Geloest wie beim Tagesbonus zwanzig Zeilen weiter
     * oben: Die Wache bekommt einen Lambda, der das FELD beim Aufruf liest.
     *
     * <p>{@code null} heisst nein, und das deckt genau den Fall, den die
     * Startmeldung von {@code richteShopsEin} schon verspricht: Bei stummer
     * Datenbank gibt es keine Shops, also auch keinen Handel - und dann ist jedes
     * Schild wieder ein gewoehnlicher heikler Block.
     */
    private Shopklick shopklick;
    /** Die Shopbesitzer-Meldung [13.12.2026, K44 Nacharbeit] - entsteht mit den Shops. */
    private Shopmeldung shopmeldung;

    /** Fuer {@code /shop bund einlesen} - {@code null}, solange es keine Shops gibt. */
    private Shopwache shopwache;

    /**
     * Die Ladenmiete - entsteht erst, wenn Verzeichnis UND Ablage stehen.
     *
     * <p>Ein Feld und keine lokale Variable, weil zwei Stellen sie brauchen: der Befehl
     * {@code /laden} und - ab Teil C - der taegliche Lauf.
     */
    private Mietbuch mietbuch;

    /**
     * Das Abholfach als Naht - ein Feld, weil zwei Stellen es brauchen: der Befehl
     * {@code /laden abholfach} und die {@link Mietwache} beim Beitritt.
     */
    private Abholbuch abholbuch;

    /**
     * Der Mitfahrer im Spielzeittakt [Teil C] - ein Feld, weil der Takt ihn braucht und
     * er VOR der Spielzeitwache entstehen muss.
     */
    private Mietwache mietwache;

    /**
     * Der Tagesbonus - ein Feld, obwohl ihn nur zwei Stellen halten.
     *
     * <p>Der Grund ist die REIHENFOLGE: Die Befehle entstehen vor dem Spielzeittakt, und
     * der Bonus entsteht mit dem Takt. Die Auskunft fuer {@code /mark} liest darum das
     * Feld beim Aufruf und nicht beim Bauen - zu diesem Zeitpunkt steht es.
     */
    private Tagesbonus tagesbonus;

    /**
     * Die Ladeneinheiten der Markthalle - NUR BEIM START gelesen.
     *
     * <p>Ein Ort und kein Wert: Verschiebt ein Neuladen den Bereich einer Einheit, haette
     * ein Mieter von einem Augenblick auf den anderen einen anderen Raum. Dieselbe
     * Entscheidung wie bei den Welten und ihren Toren.
     */
    private Ladenverzeichnis ladenverzeichnis = Ladenverzeichnis.ohneEinheiten();

    /**
     * Je Bauwelt die Zustaendigkeit - EINMAL gebaut, zweimal gebraucht.
     *
     * <p>Die Weltwache braucht sie fuer die Grenzregeln, das Shopbuch fuer die Frage
     * "ist das privates Bauland". Zweimal zu bauen hiesse zwei Karten, die eines
     * Tages auseinanderlaufen - und die zweite entstuende in einer Methode, in der
     * liste gar nicht mehr in Reichweite ist.
     */
    private Map<String, Zustaendigkeit> bauwelten = Map.of();

    /** In welcher Welt die Markthalle steht - ohne Namensraum, wie in der config.yml. */
    private String ladenwelt = Ladenliste.VORGABE_WELT;

    /** In welcher Welt die Stadtfelder liegen - ohne Namensraum, wie in der config.yml. */
    private String freistadtwelt = Freistadtliste.VORGABE_WELT;

    /** In welcher Welt die Inselfelder liegen - ohne Namensraum, wie in der config.yml. */
    private String inselwelt = Inselliste.VORGABE_WELT;

    /** In welcher Welt die Wolkenfelder liegen - ohne Namensraum, wie in der config.yml. */
    private String wolkenwelt = Wolkenliste.VORGABE_WELT;

    /**
     * Die Regel ueber die Meerinseln - {@code null}, solange die Welt fehlt.
     *
     * <p>Dieselbe Form wie beim Freistadtbuch: Ein fehlendes Buch kostet den Start
     * NICHT, {@code /werder} sagt es dann. Aus der Markstadt kommen die
     * Parzellennummern, aus Hafenwerder kommt nichts, was der Rest des Spiels braucht.
     */
    private Inselbuch inselbuch;

    /**
     * Die Hand, die in Hafenwerder den Fang tauscht - {@code null} ohne Inselwelt.
     *
     * <p>Ein Feld und keine oertliche Groesse, aus demselben Grund wie bei den anderen
     * Wachen: Sie wird am Server angemeldet, und wer sie nur in einer Methode haelt,
     * kann sie beim Abschalten nicht mehr finden.
     */
    private Angelwache angelwache;

    /**
     * Der Schutz von Hafenwerder - {@code null}, solange es das Buch nicht gibt.
     *
     * <p>Wird von der Schutzwache SPAET gelesen, wie die Stadtwache: Sein Buch entsteht
     * erst in {@code richteInselnEin()}, und bis dahin ist die Regel nie zustaendig.
     */
    private Inselwache inselwache;

    /** Die Regel ueber die Wolkeninseln - {@code null}, solange die Welt fehlt. */
    private Wolkenbuch wolkenbuch;

    /** Der Schutz von Wolkenwerder - {@code null}, solange es das Buch nicht gibt. */
    private Wolkenwache wolkenwache;

    /**
     * Punkte, Rangliste und Biomwechsel - {@code null} unter denselben Bedingungen wie
     * {@link #aufgabenbuch}.
     *
     * <p>EIN Buendel und nicht vier Felder, weil die vier zusammen oder gar nicht
     * entstehen - siehe {@link WolkeBefehle.Pflege}.
     */
    private WolkeBefehle.Pflege wolkenpflege;

    /**
     * Die Regel ueber die Herausforderungen - {@code null}, solange die Welt fehlt ODER
     * die Inselstaende nicht zu lesen waren.
     *
     * <p><b>Die zweite Haelfte ist die wichtige</b>: Ein Aufgabenbuch auf einem
     * ungefuellten Zwischenspeicher saehe jede Insel bei Stufe 0 - die Tafel nennte
     * erfuellte Aufgaben als offen, und jeder Abgabeversuch liefe am Riegel der Ablage
     * auf. Lieber keine Tafel, laut gemeldet, als eine, die falsch ist.
     */
    private Aufgabenbuch aufgabenbuch;

    /**
     * Der Zustand der Wolkeninseln - als {@link ZwischenspeicherWolken}, nicht als
     * {@code Wolkenablage}.
     *
     * <p><b>Der Typ ist hier die Sache selbst</b>, wie bei {@link #shopablage}: Dieses
     * Feld muss {@code fuellen()} koennen, und das steht nur am Zwischenspeicher. Haette
     * es den Schnittstellentyp, braeuchte der Start einen Abwaertstest.
     *
     * <p>Und der Zwischenspeicher ist hier kein Sparen, sondern die Sache: Der
     * Kobbelsteingenerator fragt bei JEDEM gebildeten Block nach der Insel-Stufe. Zwei
     * Datenbankabfragen an dieser Stelle waeren derselbe Fehler, den
     * {@link ZwischenspeicherBerufe} schon einmal geloest hat.
     */
    private ZwischenspeicherWolken wolkenstaende;

    /**
     * Die Hand, die eine Startinsel setzt.
     *
     * <p>Ein Feld und kein Wert je Aufruf, weil sie die GEOMETRIE haelt - dieselbe, die
     * der Generator benutzt. Die Welt bekommt sie erst beim Setzen gereicht: Sie kann
     * beim Start gefehlt haben und spaeter da sein.
     */
    private final Wolkenaufbau wolkenaufbau = new Wolkenaufbau(wolken.plan());

    /**
     * Die Regel ueber das Gruenden - {@code null}, solange die Welt fehlt.
     *
     * <p>Ein fehlendes Buch kostet den Start NICHT, anders als bei der Markstadt: Aus
     * jener kommen die Parzellennummern, ohne sie gibt es kein Parzellensystem. Eine
     * fehlende Freistaedtewelt macht nur {@code /freistadt} nutzlos, und das sagt der
     * Befehl dann selbst. Dasselbe Vorgehen wie bei der Ladenwelt.
     */
    private Freistadtbuch freistadtbuch;

    /**
     * Kosmetikhaus und Stadtausbau, damit der Stadtschmuck je Stufe [C1 Vorteil b] gilt,
     * gleich welches zuerst entsteht - wer als zweites kommt, verbindet beide.
     */
    private Kosmetikhaus kosmetikhausFuerAusbau;
    private de.freimarken.kern.Stadtausbau ausbauFuerKosmetik;

    /**
     * Der Besuchsstempel der Freistaedte - {@code null}, solange es kein Buch gibt.
     *
     * <p>Ein Feld und keine lokale Grosse, aus demselben Grund wie bei stadtwache:
     * Gebaut wird er in richteFreistaedteEin, gebraucht erst in richteSpielzeitEin.
     */
    private Besuchslauf besuchslauf;

    /**
     * Die taegliche Ladengebuehr - {@code null} ohne Freistadtbuch ODER ohne Shops.
     *
     * <p>Gebaut in richteShopsEin, denn dort entsteht das Shopbuch - und gebraucht
     * eine Zeile spaeter im Spielzeittakt. Zwei Bedingungen fuer EIN Feld, und darum
     * steht die Pruefung dort und nicht hier.
     */
    private Ladengebuehrlauf ladengebuehrlauf;

    /** Der taegliche Verfall - {@code null}, solange es kein Freistadtbuch gibt. */
    private Verfallslauf verfallslauf;

    /**
     * Der Bauschutz der Freistaedte - {@code null}, solange es kein Freistadtbuch gibt.
     *
     * <p>Wird von der {@link Schutzwache} SPAET gelesen: Jene entsteht achtzig Zeilen
     * vor {@link #richteFreistaedteEin()}, und ohne Buch gibt es keine Geometrie, nach
     * der diese Regel urteilen koennte. Dieselbe Form wie beim Shopklick daneben, und
     * aus demselben Grund - ein Zirkel, den nur ein spaet gelesenes Feld aufloest.
     */
    private Stadtwache stadtwache;

    /**
     * Die Grundstuecke in den Staedten - mit Zwischenspeicher davor.
     *
     * <p>Wie beim Lager: {@code darfBauen} laeuft bei jedem gesetzten Block, und das
     * darf keine Abfrage ueber das Netz werden. Anders als dort ist dieser
     * Zwischenspeicher VOLLSTAENDIG und ohne Verfall - die Rechnung dazu steht an
     * {@link ZwischenspeicherGrundstuecke}.
     */
    private ZwischenspeicherGrundstuecke grundstuecksablage;

    /** Das Buch der Grundstuecke - {@code null}, wenn die Welt oder das Mass fehlt. */
    private Grundstuecksbuch grundstuecksbuch;

    /**
     * Die abgesteckten Ecken je Spieler - fluechtig.
     *
     * <p>Hier und nicht in den Befehlen: Beim Abmelden wird {@code vergiss} gerufen, und
     * das braucht einen Zuhoerer. Zwei Buecher waeren zwei Absteckungen, und der Spieler
     * saehe seine Ecken je nach Befehl.
     */
    private final Absteckbuch absteckbuch = new Absteckbuch();

    /**
     * Die Ziele von {@code /warp} - ein FELD, weil zwei Stellen sie brauchen.
     *
     * <p>{@code richteReisenEin} baut daraus den Warpbefehl, das Freistadtbuch fragt sie,
     * ob ein Stadtname einer Welt gehoert. Zwei Verzeichnisse waeren zwei Listen
     * derselben Welten, und die zweite bekaeme eine neue Welt nicht mit.
     */
    private Warpverzeichnis warpverzeichnis = Warpverzeichnis.ausWelten(List.of());

    /**
     * Der Weltschluessel zu einem NAMEN aus der {@code config.yml}.
     *
     * <p><b>Die Datei schreibt Namen, die Welt traegt Schluessel.</b> In der
     * {@code config.yml} steht {@code laeden.welt: altfurt} und
     * {@code reisen.ankunftswelt: altfurt}; {@code World.key().asString()} gibt
     * dagegen {@code freimarken:altfurt}. Wer das eine mit dem anderen vergleicht,
     * bekommt IMMER "ungleich" - und je nach Stelle heisst das: eine Absage, die
     * niemand versteht, oder ein Schutz, der schweigend nicht greift.
     *
     * <p><b>Gefunden am 09.11.2026 im Spiel</b>, nicht in einer Probe: {@code /laden
     * mieten} sagte "Die Markthalle steht in Altfurt - dort wird gemietet", mitten
     * in Altfurt. Dahinter steckten noch zwei stumme Fehler derselben Art - der
     * Ladenschutz hielt sich ueberall fuer nicht zustaendig, und {@code Ladenware}
     * fand die Ladenwelt nie, raeumte also keine Truhe. Die Proben sahen nichts: Sie
     * geben den Schluessel schon fertig herein, und damit pruefen sie eine andere
     * Eingabe als die Wirklichkeit.
     *
     * <p>Darum entsteht der Schluessel HIER und an keiner zweiten Stelle. Ein
     * handgeschriebenes {@code "freimarken:" + name} stand vorher bei
     * {@link MarktBefehle} und war richtig - aber genau diese Handarbeit ist es, die
     * an der naechsten Stelle vergessen wird.
     */
    private String weltschluessel(String name) {
        return new NamespacedKey(this, name).asString();
    }

    /**
     * Eine Welt dieses Plugins nach ihrem kurzen Namen aus der config.yml ({@code altfurt}).
     *
     * <p>NICHT {@code getServer().getWorld(name)}: Die Welten entstehen mit
     * {@code WorldCreator.ofKey}, und ihr {@code getName()} traegt den Namensraum als
     * Ordnerpfad - die Suche nach dem kurzen Wort findet darum nichts. Gemessen am
     * 05.12.2026 auf dem Probeserver: Rundgang und Fundstuecke hatten so keine Welt,
     * und keine Wache hoerte zu. Gesucht wird ueber denselben Schluessel wie bei
     * {@link #weltschluessel}.
     */
    private org.bukkit.World eigeneWelt(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return getServer().getWorld(new NamespacedKey(this, name));
    }

    /**
     * Der Ordner, in dem Paper ab 26.1 die Welten dieses Plugins ablegt:
     * {@code <level-name>/dimensions/<namensraum>} unter dem Weltbehaelter - dieselbe Stelle,
     * die der Manager (live_start_service._weltordner) nennt. Der Name der Hauptwelt ist
     * level-name; ohne geladene Welt gilt die Vorgabe {@code world}. Nicht auf echtem Paper
     * gemessen [U44]: Liegt der Ordner anders, findet der Umzug nichts und tut nichts.
     */
    private java.nio.file.Path weltenOrdner() {
        java.io.File behaelter = getServer().getWorldContainer();
        if (behaelter == null) {
            return null;
        }
        String hauptwelt = getServer().getWorlds().isEmpty() ? "world"
                : getServer().getWorlds().get(0).getName();
        return behaelter.toPath().resolve(hauptwelt)
                .resolve("dimensions").resolve(new NamespacedKey(this, "x").getNamespace());
    }

    /**
     * Die Grenze des Grundes an dieser Stelle - fuer den Vermesserstab [J6]. EINE Frage
     * ({@link de.freimarken.kern.Grenzen#am}) ueber die Buecher, die in ihrer Welt ohnehin
     * entscheiden: zuerst die Ladeneinheit (wie die Schutzwache), dann das Buch der Weltart.
     * Weltschluessel wie die Wachen: {@code key().asString()}. Bei einer Gruppe von Parzellen
     * zeigt sie nur die Zelle, auf der er steht.
     */
    private Optional<de.freimarken.kern.Grenzen.Grenze> grenzeAm(org.bukkit.Location ort) {
        World w = ort.getWorld();
        Weltangabe angabe = w == null ? null : angabeZu(w);
        if (angabe == null) {
            return Optional.empty();
        }
        String k = w.key().asString();
        List<de.freimarken.kern.Grenzen.Frage> fragen = new ArrayList<>();
        if (k.equals(weltschluessel(ladenwelt))) {
            fragen.add((x, y, z) -> {
                de.freimarken.kern.Ladeneinheit e = ladenverzeichnis.anDerStelle(x, y, z);
                if (e == null) {
                    return Optional.empty();
                }
                de.freimarken.kern.Mietvertrag v =
                        mietablage == null ? null : mietablage.fuerEinheit(e.name());
                return Optional.of(de.freimarken.kern.Grenzen.ausLaden(e,
                        v == null ? null : v.mieter()));
            });
        }
        fragen.add(switch (angabe.art()) {
            case RASTER -> (x, y, z) -> {
                if (buch == null) {
                    return Optional.empty();
                }
                var plan = buch.plan();
                Optional<Parzelle> p = buch.zustaendigerBesitz(k, x, z);
                if (p.isEmpty() && (plan.feldBei(x, z) != Rasterplan.Feld.PARZELLE
                        || !buch.grenze().enthaelt(x, z))) {
                    return Optional.empty();
                }
                return Optional.of(de.freimarken.kern.Grenzen.imRaster(
                        de.freimarken.kern.Grenzen.Art.PARZELLE, plan.rasterWeiteX(),
                        plan.rasterWeiteZ(), plan.parzellenBreite(), plan.parzellenTiefe(),
                        plan.parzelleX(x), plan.parzelleZ(z),
                        p.map(Parzelle::eigentuemer).orElse(null), null));
            };
            case STADTFELDER -> (x, y, z) -> {
                if (freistadtbuch == null) {
                    return Optional.empty();
                }
                Optional<de.freimarken.kern.Grundstueck> g =
                        freistadtbuch.grundstueckAn(k, x, z);
                if (g.isPresent()) {
                    return Optional.of(de.freimarken.kern.Grenzen.ausZellen(g.get().flaeche(),
                            de.freimarken.kern.Stadtfeldplan.ZELLE_KANTE, g.get().eigentuemer()));
                }
                var plan = freistadtbuch.plan();
                return freistadtbuch.stadtAn(k, x, z).map(stadt ->
                        de.freimarken.kern.Grenzen.imRaster(
                                de.freimarken.kern.Grenzen.Art.STADT, plan.rasterWeite(),
                                plan.feldKante(), stadt.x(), stadt.z(), stadt.eigentuemer(),
                                stadt.name()));
            };
            case INSELN -> (x, y, z) -> {
                if (inselbuch == null) {
                    return Optional.empty();
                }
                var plan = inselbuch.plan();
                Optional<Parzelle> p = inselbuch.inselAn(k, x, z);
                if (p.isEmpty() && (plan.feldBei(x, z) != de.freimarken.kern.Inselplan.Feld.INSELFELD
                        || !inselbuch.grenze().enthaelt(x, z)
                        || plan.istAnkunftsinsel(plan.feldNummer(x), plan.feldNummer(z)))) {
                    return Optional.empty();
                }
                return Optional.of(de.freimarken.kern.Grenzen.imRaster(
                        de.freimarken.kern.Grenzen.Art.INSEL, plan.rasterWeite(),
                        plan.feldKante(), plan.feldNummer(x), plan.feldNummer(z),
                        p.map(Parzelle::eigentuemer).orElse(null), null));
            };
            case WOLKEN -> (x, y, z) -> {
                if (wolkenbuch == null) {
                    return Optional.empty();
                }
                var plan = wolkenbuch.plan();
                Optional<Parzelle> p = wolkenbuch.inselAn(k, x, z);
                if (p.isEmpty() && (plan.feldBei(x, z) != de.freimarken.kern.Wolkenplan.Feld.WOLKENFELD
                        || !wolkenbuch.grenze().enthaelt(x, z)
                        || plan.istAnkunftsfeld(plan.feldNummer(x), plan.feldNummer(z)))) {
                    return Optional.empty();
                }
                return Optional.of(de.freimarken.kern.Grenzen.imRaster(
                        de.freimarken.kern.Grenzen.Art.WOLKE, plan.rasterWeite(),
                        plan.feldKante(), plan.feldNummer(x), plan.feldNummer(z),
                        p.map(Parzelle::eigentuemer).orElse(null), null));
            };
            case FLACH, GEWOEHNLICH, LEER -> null;
        });
        return de.freimarken.kern.Grenzen.am(fragen, ort.getBlockX(), ort.getBlockY(),
                ort.getBlockZ());
    }

    /** Der erste Heimatpunkt des Spielers - fuer die Wegweisung der Laterne [J6]. */
    private org.bukkit.Location ersterHeimatpunkt(Player wer) {
        if (heimatablage == null) {
            return null;
        }
        List<de.freimarken.kern.Heimatablage.Punkt> punkte = heimatablage.punkte(
                wer.getUniqueId(), de.freimarken.kern.Heimatwerte.Art.HEIM);
        if (punkte.isEmpty()) {
            return null;
        }
        de.freimarken.kern.Heimatablage.Punkt p = punkte.get(0);
        NamespacedKey schluessel = NamespacedKey.fromString(p.welt());
        World welt = schluessel == null ? null : getServer().getWorld(schluessel);
        return welt == null ? null : new org.bukkit.Location(welt, p.x(), p.y(), p.z());
    }

    /**
     * Die Berufsfaehigkeiten [08.12.2026, E2, J2]. Die Weltfrage aus DENSELBEN Mengen wie
     * Verdienst (markierteWelten), Stadtfrieden und Reise (Zutrittsregel) - keine zweite
     * Liste. Stadtfrieden und Zutritt werden beim Aufruf gelesen: Sie entstehen spaeter.
     */
    private void richteFaehigkeitenEin(Set<String> arbeitswelten, Verdienstbuch verdienstbuch) {
        Set<String> welten = Set.copyOf(arbeitswelten);
        java.util.function.Function<java.util.UUID, Set<String>> gehalten =
                wer -> new java.util.HashSet<>(berufsablage.lies(wer).berufe());
        java.util.function.Predicate<org.bukkit.block.Block> gesetzt = block -> marken.istMarkiert(
                new de.freimarken.kern.Blockort(block.getWorld().key().asString(),
                        block.getX(), block.getY(), block.getZ()));
        java.util.function.Function<Player, de.freimarken.kern.Faehigkeitsregel.Lage> lage =
                wer -> {
                    World w = wer.getWorld();
                    boolean frieden = stadtfrieden == null || stadtfrieden.imFrieden(w);
                    return new de.freimarken.kern.Faehigkeitsregel.Lage(
                            welten.contains(w.key().asString()), frieden,
                            Zutrittsregel.pruefe(angabeZu(w), wer::hasPermission).isEmpty(),
                            weltnameZu(w));
                };
        java.util.function.BiPredicate<Player, org.bukkit.Location> darf = (wer, ort) ->
                schutzwache == null
                        || schutzwache.darfHandeln(wer, de.freimarken.kern.Tat.BAUEN, ort);
        // Die Werkzeugfunktionen [J6]: DIESELBE Lage, dieselbe Grund- und Markenfrage wie
        // der Erzspuersinn - keine zweite Weltliste. Das Werkzeugbuch entsteht beim Schmied.
        Werkzeughand werkzeughand = new Werkzeughand(wer -> {
            de.freimarken.kern.Faehigkeitsregel.Lage l = lage.apply(wer);
            return l.arbeitswelt() && !l.frieden();
        }, darf, gesetzt, () -> werkzeugbuch, () -> uhr.millis());
        // Vermesserstab: die Buecher der Welten, gefragt ueber Grenzen.am [J6].
        werkzeughand.setzeVermesser(this, this::grenzeAm, () -> sprache);
        Laterne laterne = new Laterne(this, () -> werkzeugbuch, this::ersterHeimatpunkt,
                () -> uhr.millis());
        laterne.setzeSprache(() -> sprache);
        werkzeughand.setzeLaterne(laterne);
        getServer().getPluginManager().registerEvents(werkzeughand, this);
        getServer().getPluginManager().registerEvents(laterne, this);
        laterne.starte();
        getServer().getPluginManager().registerEvents(new Sammelbeutel(() -> werkzeugbuch,
                () -> sprache), this);
        Faehigkeitshand hand = new Faehigkeitshand(this, lage, gesetzt,
                wer -> {
                    Set<String> b;
                    try {
                        b = gehalten.apply(wer.getUniqueId());
                    } catch (RuntimeException fehler) {
                        b = Set.of();
                    }
                    Set<String> feste = b;
                    var v = wirtschaft.werte().verdienst();
                    return wesen -> Verdienstwache.zahltWesen(v, wesen)
                            && de.freimarken.kern.Verdienstregel.pfennige(v, feste,
                                    de.freimarken.kern.Taetigkeit.TOETEN,
                                    Verdienstwache.namenVon(wesen.getType()), 0, false) > 0L;
                }, darf);
        faehigkeiten = new Faehigkeiten(() -> wirtschaft.werte().berufsstufen(), gehalten,
                wer -> berufsstufenbuch.stufen(wer),
                (wer, jetzt) -> wettbewerbsbuch != null && wettbewerbsbuch.dabei(wer, jetzt),
                uhr, sprache, hand);
        hand.setzeFaehigkeiten(faehigkeiten);
        // Abklingnachlass [P44, C3]: aus der Fertigkeitsstufe (die Wache entsteht spaeter,
        // darum ueber das Feld gefragt; ohne sie keiner).
        faehigkeiten.setzeAbklingNachlass((wer, beruf) -> {
            Fertigkeitswache fw = fertigkeitswache;
            return fw == null ? 0 : fw.abklingNachlass(wer, beruf);
        });
        // Saubere Beute nur, solange seine Stundenmenge toeten nicht voll ist [Gutachten
        // J4a] - dieselbe Grenze, an der die Verdienstwache das Zahlen einstellt.
        hand.setzeStundeVoll(wer -> verdienstbuch.stundeVoll(wer,
                de.freimarken.kern.Taetigkeit.TOETEN));
        // Reiche Beute [P44]: der Wurf bei der Fertigkeitswache (sie entsteht spaeter, darum
        // ueber das Feld gefragt; ohne sie nie). Dieselben gehaltenen Berufe wie der Lohn und
        // dieselbe Weltfrage wie Verdienstwache.verdiene (Welt des Toeters unter den
        // Arbeitswelten) - in einer Welt ohne Verdienst zaehlt kein Kill, also auch kein +1.
        hand.setzeReicheBeute((wer, wesen) -> {
            Fertigkeitswache fw = fertigkeitswache;
            if (fw == null || !welten.contains(wer.getWorld().key().asString())) {
                return List.of();
            }
            Set<String> b;
            try {
                b = gehalten.apply(wer.getUniqueId());
            } catch (RuntimeException fehler) {
                return List.of();
            }
            return fw.wurfBeute(wer.getUniqueId(), b,
                    Verdienstwache.namenVon(wesen.getType()));
        });
        // Das Geruest [J4g]: Leihstapel ueber die Leihgaben (sie entstehen spaeter, darum
        // ueber einen Griff), Register im Chunk, Ablauf nach der Wanduhr.
        Geruestwache geruestwache = new Geruestwache(this, () -> leihgaben,
                () -> uhr.millis());
        geruestwache.setzeFaehigkeiten(faehigkeiten);
        hand.setzeGeruest(geruestwache);
        getServer().getPluginManager().registerEvents(geruestwache, this);
        geruestwache.starte();
        // Die Feldwerkbank [J4b] oeffnet ihr Wahlmenue ueber eine EIGENE Menuehand.
        hand.wirkung().setzeMenue(new Menuehand(sprache, getLogger()), sprache);
        if (berufsbefehle != null) {
            berufsbefehle.setzeFaehigkeiten(faehigkeiten);
            Faehigkeiten f = faehigkeiten;
            berufsbefehle.setzeNachAblegen(wer -> {
                Player p = getServer().getPlayer(wer);
                if (p != null) {
                    f.beendeAlle(p, Faehigkeiten.Endgrund.BERUFSWECHSEL);
                }
            });
        }
        if (wettbewerbBefehle != null) {
            wettbewerbBefehle.setzeNachAnmeldung(faehigkeiten::beimAnmelden);
        }
        getServer().getPluginManager().registerEvents(hand, this);
        Faehigkeitswirkung faehigkeitswirkung = hand.wirkung();
        getServer().getPluginManager().registerEvents(faehigkeitswirkung, this);
        getServer().getPluginManager().registerEvents(new Faehigkeitswache(faehigkeiten,
                gehalten, uhr, (was, ticks) -> getServer().getScheduler()
                        .runTaskLater(this, was, ticks)), this);
        // Der Massenabbau [J3]: dieselbe Markenfrage wie der Erzspuersinn, der Lauf am
        // Ende-Haken der Hand, der Lohnanteil an der EINEN Rechenstelle der Verdienstwache.
        Kettenabbau kettenabbau = new Kettenabbau(this, faehigkeiten, gesetzt);
        hand.setzeKette(kettenabbau);
        getServer().getPluginManager().registerEvents(kettenabbau, this);
        verdienstwache.setzeKettenanteil(kettenabbau::anteil);
        verdienstwache.setzeZusatzblock(kettenabbau::imEigenenAbbau);
        // Reste aus der Zeit vor einem Neuladen (Glueck am Spieler) gleich beim Start
        // raeumen [Gutachten J4a] - nicht erst beim naechsten Beitritt.
        for (Player p : getServer().getOnlinePlayers()) {
            faehigkeiten.beendeAlle(p, Faehigkeiten.Endgrund.BEITRITT);
        }
    }

    /** Der Name einer geladenen Welt in der config.yml - {@code null} fuer eine fremde. */
    private String weltnameZu(World w) {
        for (Map.Entry<String, World> e : welten.entrySet()) {
            if (e.getValue().equals(w)) {
                return e.getKey();
            }
        }
        return null;
    }

    /** Der Eintrag der config.yml zu einer geladenen Welt - {@code null} fuer eine fremde. */
    private Weltangabe angabeZu(World w) {
        for (Map.Entry<String, World> e : welten.entrySet()) {
            if (e.getValue().equals(w)) {
                return angaben.get(e.getKey());
            }
        }
        return null;
    }

    /**
     * Der Stadtfrieden [06.12.2026] - kein Schaden, kein Hunger, nur Tueren anklickbar in
     * den Welten aus {@code frieden.welten}. Nur beim Start gelesen; immer angemeldet,
     * eine leere Liste ist eine Wache ohne Welt.
     */
    private void richteStadtfriedenEin() {
        stadtfrieden = Stadtfrieden.baue(
                Stadtfrieden.Werte.aus(getConfig().getConfigurationSection("frieden")),
                this::weltschluessel, this::eigeneWelt, sprache, getLogger(),
                // Die Kette [B3]: Was sie ERLAUBT (Mieter im Haus), sperrt der Frieden
                // nicht; spaet, die Schutzwache baut sie erst danach.
                Schutzwache.Ortsregel.spaet(() -> ortsregeln));
        getServer().getPluginManager().registerEvents(stadtfrieden, this);
    }

    /**
     * Die Werkstatt-Sperren [07.12.2026, E10/E4] - Reparieren und Verzieren nur beim
     * Schmied. Nur beim Start gelesen; IMMER angemeldet, {@code werkstatt.an: false} ist
     * eine Wache, die nichts sperrt. Der Bericht nennt, was wirklich gilt.
     */
    private void richteWerkstattEin() {
        List<String> klagen = new ArrayList<>();
        var abschnitt = getConfig().getConfigurationSection("werkstatt");
        var werte = Werkstattwache.werteAus(abschnitt, klagen);
        var hand = Werkstattwache.ueberBukkit(werte.mendingErsatz(), klagen);
        klagen.forEach(getLogger()::severe);
        getServer().getPluginManager().registerEvents(
                new Werkstattwache(werte, hand, sprache), this);
        getLogger().info(werte.bericht());
    }
    private Berufsablage berufsablage;
    /** Die gekauften Berufsstufen [08.12.2026, E2, J1]. */
    private de.freimarken.kern.Berufsstufenablage berufsstufenablage;
    /** Die Spezialwerkzeuge [08.12.2026, E3, J5a]. */
    private de.freimarken.kern.Werkzeugablage werkzeugablage;
    /** Wer schon einen Laden- oder Inselnamen gesetzt hat [J7-Rest] - je Betriebsart. */
    private de.freimarken.kern.Namensmerker namensmerker;
    /** Kauf und Zuschlag der Berufsstufen [J1] - gesetzt mit der Verdienstwache. */
    private de.freimarken.kern.Berufsstufenbuch berufsstufenbuch;

    /**
     * Auf welcher Stufe der Leiter ein Spieler steht - Schritt 12 Teil C.
     *
     * <p>KEIN Zwischenspeicher, anders als bei den Berufen: Gelesen wird einmal je
     * Beitritt und einmal je Taktschlag. Das sind bei zwanzig Spielern keine Zahlen,
     * fuer die sich eine zweite Wahrheit ueber den Rang lohnte.
     */
    private Rangablage rangablage;

    /**
     * Welche Teamrollen ein Spieler hat - Schritt 16a Teil A.
     *
     * <p>KEIN Zwischenspeicher, aus demselben Grund wie beim Rang: Gelesen wird einmal je
     * Beitritt und sonst nur, wenn ein Betreiber {@code /team} tippt. Und mit einem
     * strengeren Grund daneben - eine gemerkte Rollenliste waere eine zweite Wahrheit
     * darueber, wer moderieren darf. Ein Entzug, der erst nach dem Ablauf eines
     * Zwischenspeichers wirkt, ist genau der Fall, in dem man ihn ausspricht.
     */
    private Teamablage teamablage;

    /**
     * Wo die Meldungen liegen - Schritt 16a Teil C.
     *
     * <p>KEIN Zwischenspeicher, aus demselben Grund wie beim Rang und beim Team:
     * Gelesen wird einmal je Beitritt (die wartenden Antworten) und sonst nur, wenn
     * ein Moderator {@code /meldung} tippt. Dazu ein strengerer Grund: Eine gemerkte
     * Meldungsliste waere eine zweite Wahrheit darueber, was anliegt - und zwei
     * Moderatoren, die denselben zwischengespeicherten Stand sehen, nehmen dieselbe
     * Meldung. Genau dagegen steht der Riegel in der Ablage.
     */
    private Meldeablage meldeablage;

    /** Die Fehlerberichte aus {@code /bugreport} [27.12.2026] - ohne Zwischenspeicher. */
    private de.freimarken.kern.Fehlerablage fehlerablage;

    /** Bringt die Antworten des Managers - {@code null} bis {@link #richteFehlerboteEin}. */
    private Fehlerbote fehlerbote;

    /** Der Rueckweg der Fehlerberichte: sofort oder beim Betreten. */
    private void richteFehlerboteEin() {
        fehlerbote = new Fehlerbote(fehlerablage, sprache,
                wer -> getServer().getPlayer(wer), uhr::instant, getLogger());
        getServer().getPluginManager().registerEvents(fehlerbote, this);
    }

    /** Baut {@code /bugreport} - Ort und Ansagekreis wie bei {@code /melden}. */
    private FehlerBefehle fehlerBefehle() {
        return new FehlerBefehle(new de.freimarken.kern.Fehlerbuch(fehlerablage,
                () -> wirtschaft.werte().melden()), sprache,
                // Der Schluessel und nicht der Name: Der Manager zeigt damit einen fertigen
                // Sprungbefehl (/execute in <schluessel> run tp).
                spieler -> new MeldeBefehle.Ort(spieler.getWorld().getKey().asString(),
                        spieler.getLocation().getBlockX(),
                        spieler.getLocation().getBlockY(),
                        spieler.getLocation().getBlockZ()),
                spieler -> "Freimarken " + getPluginMeta().getVersion() + ", Minecraft "
                        + getServer().getMinecraftVersion() + ", Modus "
                        + spieler.getGameMode().name().toLowerCase(java.util.Locale.ROOT)
                        + ", Hand " + spieler.getInventory().getItemInMainHand().getType()
                                .getKey().getKey(),
                () -> {
                    List<net.kyori.adventure.audience.Audience> kreis =
                            new java.util.ArrayList<>();
                    for (org.bukkit.entity.Player wer : getServer().getOnlinePlayers()) {
                        if (wer.hasPermission(MeldungBefehle.RECHT)) {
                            kreis.add(wer);
                        }
                    }
                    return kreis;
                },
                uhr::instant, getLogger());
    }

    /**
     * Die Wache, die die Antworten beim Beitritt ausliefert.
     *
     * <p>Als Feld, damit ein spaeterer Aufrufer sie rufen kann - etwa ein Befehl, der
     * die Antworten auf Wunsch noch einmal zeigt. Heute hoert nur der Beitritt zu.
     */
    private Meldewache meldewache;

    /**
     * Wo die Strafen liegen - Plan 12c.3 [Schritt 16a Teil B].
     *
     * <p><b>KEIN Zwischenspeicher</b>, aus demselben Grund wie beim Rang, beim Team und
     * bei den Meldungen - und hier mit dem strengsten Grund von allen: Ein
     * zwischengespeicherter Stand, der nach dem AUFHEBEN einer Strafe noch die alte
     * Zeile haelt, ist eine Stummschaltung, die weiterwirkt, nachdem sie zuruecknahm
     * wurde. Gelesen wird einmal je Beitritt und je Chatzeile, jeweils auf einen Index.
     */
    private Strafablage strafablage;

    /**
     * Die Wache, die Strafen WIRKSAM macht - Tuer, Chat und gesperrte Befehle.
     *
     * <p>Als Feld wie {@link #meldewache}: Ohne sie ist der ganze Teil unsichtbar
     * wirkungslos - der Kern prueft die Rechte, die Ablage haelt die Strafe, die
     * Bannliste zeigt sie, und kein gesperrter Spieler merkt davon etwas.
     */
    private Strafwache strafwache;

    /**
     * Wer gerade einsieht - Plan 12c.3 [Schritt 16a Teil D].
     *
     * <p><b>EIN Exemplar fuer VIER Fragesteller</b>, und das ist der ganze Grund, warum
     * es ein Feld ist: Die Schutzwache, die Shopwache und die Einrichtungswache fragen
     * ihn beim Oeffnen eines Behaelters, die Einsichtswache bei jedem Klick darin. Zwei
     * Exemplare waeren zwei Wahrheiten darueber, wer einsieht - und dann geht die Kiste
     * auf, waehrend das Nehmen nicht gesperrt ist.
     *
     * <p>Im Arbeitsspeicher und ausdruecklich KEINE Tabelle: Einsicht ist kein Besitz,
     * sie ist eine Haltung fuer die naechsten Minuten. Ueberlebte sie einen Neustart,
     * waere sie nach einem vergessenen {@code /einsehen} fuer immer an - die Begruendung
     * steht an {@code Einsichtsstand} selbst.
     */
    private Einsichtsstand einsichtsstand;

    /**
     * Ob dieser Spieler im Team ist - die EINE Quelle fuer beide Riegel.
     *
     * <p><b>Die Frage geht an die TEAMABLAGE und nicht an Bukkit</b>: Der Betroffene
     * kann offline sein, und offline hat niemand Rechte. Mit einer Rechtemenge als
     * Grundlage waere jeder Abwesende ungeschuetzt - und das ist genau der Augenblick,
     * in dem man einen Kollegen bannt.
     *
     * <p>Eine Stoerung gibt {@code true}: Wer nicht weiss, ob der Betroffene im Team
     * ist, soll ihn nicht strafen und seine Strafe nicht aufheben. Von zwei Fehlern
     * der, der sich zuruecknehmen laesst. Ist die Teamablage null - der Start ist
     * vorher abgebrochen -, gilt dasselbe.
     *
     * <p>Sie steht als Methode und nicht zweimal als Lambda: {@code Strafbuch} fragt
     * sie beim VERHAENGEN und beim AUFHEBEN, und zwei Fassungen waeren zwei, die eines
     * Tages verschieden antworten.
     */
    private boolean imTeam(java.util.UUID wer) {
        if (teamablage == null) {
            return true;
        }
        try {
            return !teamablage.lies(wer).zeilen().isEmpty();
        } catch (IllegalStateException gestoert) {
            getLogger().warning("Die Teamrollen von " + wer + " sind nicht lesbar: "
                    + gestoert.getMessage() + ". Der Spieler wird behandelt, als waere"
                    + " er im Team - eine Strafe gegen ihn und das Aufheben einer"
                    + " brauchen dann " + StrafBefehle.RECHTE.team() + ".");
            return true;
        }
    }

    /**
     * Wo die Annahme der Regeln liegt - Plan 10.1 [Schritt 13 Teil C].
     *
     * <p>Kein Zwischenspeicher: Gelesen wird einmal je Beitritt und je Klick an einem
     * Bundstand, und das ist eine Abfrage auf den Hauptschluessel. Ein
     * zwischengespeicherter Wert waere eine zweite Wahrheit darueber, ob jemand
     * zugestimmt hat - und gerade die darf es nicht geben.
     */
    private Anmeldeablage anmeldeablage;

    /**
     * Wo die zuletzt gesehenen Namen liegen - fuer die Spielerseite [Schritt 17].
     *
     * <p>Das Plugin liest sie nie; geschrieben wird beim Beitritt von der
     * {@link Namenswache}. Kein Zwischenspeicher - es gibt nichts zu lesen, das er sparen
     * koennte.
     */
    private Namensablage namensablage;

    /**
     * Wo die ausgestellten Verknuepfungscodes liegen - als Hash [Schritt 17].
     *
     * <p>Kein Zwischenspeicher: Der Leser ist die Spielerseite, und die fragt die
     * Datenbank. Ein gemerkter Stand hier saehe sie nie.
     */
    private Verknuepfablage verknuepfablage;

    /**
     * Wo die Freischaltungen des Shops ohne Abo und die Gutscheine liegen [Plan 12b.7].
     *
     * <p>Kein Zwischenspeicher: Der Manager liest die Belege aus der Datenbank, und
     * das Einloesen ist ein atomarer Griff auf die Zeile - ein gemerkter Stand hier
     * waere eine zweite Wahrheit darueber, ob ein Gutschein noch offen ist.
     */
    private Freischaltablage freischaltablage;

    /**
     * Welche Kosmetik jemand gekauft und welche er angelegt hat [Plan 15 Zeile 18a].
     *
     * <p>Kein Zwischenspeicher: Gelesen wird beim Beitritt, beim Kauf und einmal je Takt
     * fuer die Karte, und der Griff gegen den Doppelkauf gehoert an den
     * Primaerschluessel und an keinen gemerkten Stand.
     */
    private Kosmetikablage kosmetikablage;

    /**
     * Was jeder Anwesende am Namen traegt - fuer Chat, Tabliste und Kopf [Plan 15 Zeile
     * 18a, K5].
     *
     * <p>Gebaut in {@link #richteSpielzeitEin}, also NACH dem Kosmetikhaus: Dessen Meldung
     * nach einem Kauf liest dieses Feld beim Aufruf. {@code null}, wenn der Start vorher
     * abgebrochen ist - dann zeigt niemand etwas am Namen, und gekauft ist trotzdem.
     */
    private Kosmetikstand kosmetikstand;

    /**
     * Die Naht zum Haupt-Scoreboard fuer die Anzeige am Namen [Plan 15 Zeile 18a, R2].
     *
     * <p>Gebaut ganz am Anfang von {@link #onEnable} und dort gleich zum Fegen benutzt:
     * Die Reste eines Absturzes gehen weg, BEVOR irgendein Teil des Starts abbrechen kann.
     * Stand das Fegen erst in {@link #richteSpielzeitEin}, blieben die Teams nach einem
     * Start, der an der Datenbank scheiterte, in der scoreboard.dat - und nach dem
     * Entfernen des Plugins fuer immer. Ohne {@code load:} in der plugin.yml laeuft
     * onEnable erst nach den Welten (POSTWORLD), und erst dann gibt es das
     * Haupt-Scoreboard.
     */
    private Namensschild namensschild;

    /**
     * Das Beitrittsfeuerwerk [Plan 15 Zeile 18a, K6] - ein Feld, weil onDisable seine
     * geplanten Zuendungen abbricht. Gebaut in {@link #richteSpielzeitEin}, neben dem
     * Kosmetikstand, dessen Schnappschuss es beim Zuenden liest.
     */
    private Feuerwerkwache feuerwerkwache;

    /**
     * Die Karte der Freistaedte als Datei [Plan 15 Zeile 18a, K7; H42] - ein Feld, weil
     * onDisable sie beendet. {@code null} ohne Freistaedtewelt.
     */
    private Kartenziel kartenziel;

    /**
     * Der Lauf, der die Freistaedte auf die Karte bringt - Mitfahrer des Spielzeittakts.
     * Gebaut in {@link #richteKarteEin}, also VOR {@link #richteSpielzeitEin}; ein null
     * dort ist ERLAUBT (keine Karte), und genau darum faellt ein vergessenes Feld nicht
     * auf. Kosmetikwandel und Neuladen lesen das Feld beim Aufruf.
     */
    private Kartenlauf kartenlauf;
    /** /beruf und das Meisterbuch teilen EIN Exemplar - siehe {@link #berufeBefehle}. */
    private BerufeBefehle berufsbefehle;
    /** Der Stadtfrieden - als Feld, weil die Faehigkeiten ihn fragen [J2]. */
    private Stadtfrieden stadtfrieden;
    /** Wo Meisterbriefe gekauft werden [J2-Nachzug] - gesetzt mit dem Meisterbuch. */
    private java.util.function.Predicate<java.util.UUID> kaufort;
    /** Die Berufsfaehigkeiten [J2] - gebaut mit der Verdienstwache. */
    private Faehigkeiten faehigkeiten;

    /**
     * Die Regel hinter {@code /verknuepfen} - EIN Exemplar fuer den Befehl und den
     * Tageslauf. Gebaut in {@link #richteSpielzeitEin}; {@code null}, wenn der Start
     * vorher abgebrochen ist.
     */
    private Verknuepfung verknuepfung;
    // [S48] Das gemeinsame Geheimnis der Codes - einmal je Start gelesen (codegeheimnis()).
    private Codegeheimnis codegeheimnis;

    /**
     * Die EINE Stelle, die sagt, ob ein Spieler noch annehmen muss.
     *
     * <p>EIN Feld, weil drei Wege sie fragen: die Wache beim Beitritt, {@code /regeln}
     * und der Handel am Bundesmarkt. Drei Fassungen derselben Frage wichen eines Tages
     * ab - und dann boete ein Weg etwas an, was ein anderer verweigert.
     */
    private Anmeldung anmeldung;

    /**
     * Wo der Rundgangsfortschritt liegt - Plan 10.2 [Schritt 13 Teil D].
     *
     * <p>Kein Zwischenspeicher: Gelesen wird bei jedem Schritt in einen Stationsbereich,
     * und das ist eine Abfrage auf den Hauptschluessel - aber nur, solange der Spieler
     * wirklich in einem Bereich steht. Ein Zwischenspeicher waere eine zweite Wahrheit
     * darueber, wo jemand war.
     */
    private Rundgangsablage rundgangsablage;

    /**
     * Der Rundgang - die EINE Stelle, die seinen Stand kennt.
     *
     * <p>EIN Feld, weil ihn zwei fragen: die Wache beim Schritt und der Aufstiegslauf als
     * fuenfte Messquelle. Zwei Fassungen derselben Rechnung wichen eines Tages ab - und
     * dann waere ein Spieler aufgestiegen, dem {@code /rang} noch eine fehlende Station
     * anzeigt.
     */
    private Rundgang rundgang;

    /**
     * Die Platzhalterbauten Altfurts - NUR BEIM START gelesen [Plan 2.1, 23.11.2026].
     *
     * <p>Leer heisst: Es wird nichts gesetzt. Das ist erlaubt - wer Altfurt von Hand
     * gebaut hat, traegt nichts ein.
     */
    private Bautenverzeichnis platzhalterbauten = Bautenverzeichnis.ohneBauten();

    /** Die Welt, in der die Platzhalterbauten stehen. */
    private String bautenwelt = "";

    /**
     * Die Hand, die sie setzt.
     *
     * <p>Erst im {@code onEnable} gebaut und nicht beim Laden der Klasse, anders als
     * {@code wolkenaufbau}: Sie braucht die Baustoffe, und die stehen in der
     * {@code config.yml}.
     */
    private Altfurtaufbau altfurtaufbau = new Altfurtaufbau(Baustoffe.abWerk());

    /**
     * Das Verzeichnis der Stationen - NUR BEIM START gelesen.
     *
     * <p>Ab Werk leer: Die Gebaeude in Altfurt sind Handarbeit. Ein eigenes Feld, weil
     * die Wache die Welt dazu braucht und der Rundgang das Verzeichnis.
     */
    private Rundgangsverzeichnis rundgangsstationen = Rundgangsverzeichnis
            .ohneStationen();

    /** Die Welt, in der die Stationen liegen - leer, solange es keine gibt. */
    private String rundgangswelt = "";

    /** Die Wege zu den Stationen [05.12.2026] - NUR BEIM START gelesen, mit den Stationen. */
    private Map<String, de.freimarken.kern.Rundgangsweg> rundgangswege = Map.of();

    /** Wie die Fuehrung aussieht [05.12.2026] - NUR BEIM START gelesen. */
    private Fuehrungswerte rundgangsfuehrungswerte = Fuehrungswerte.VORGABE;

    /** Die Fuehrung des Rundgangs - Spur und Anzeige; gebaut mit der Rundgangswache. */
    private Rundgangsfuehrung rundgangsfuehrung;

    /** Der Befehl /rundgang - gebaut mit der Fuehrung. */
    private RundgangBefehle rundgangBefehle;

    /** Die Ziele von /weg aus wegweiser.yml [06.12.2026] - nur beim Start gelesen. */
    private Wegliste.Ergebnis wegziele = Wegliste.Ergebnis.OHNE;

    /** Die Spur von /weg - gebaut mit der Rundgangsfuehrung, deren Spur sie ruhen laesst. */
    private Wegfuehrung wegfuehrung;

    /** Der Befehl /weg - gebaut mit der Wegfuehrung. */
    private WegBefehle wegBefehle;

    /** Wo die Funde der Fundstuecke liegen [05.12.2026] - je Spieler und Stelle eine Zeile. */
    private Fundablage fundablage;

    /**
     * Die Fundstuecke in Altfurt - NUR BEIM START gelesen, Stellen und Belohnungen.
     * Ab Werk ohne Stellen: Die Bauseite traegt sie ein.
     */
    private Fundliste.Ergebnis fundliste;

    /** Das Fundbuch - die EINE Stelle, die einen Fund eintraegt und belohnt. */
    private Fundbuch fundbuch;

    /** Wo Bestzeiten, Marken und Anmeldungen der Rennen liegen [05.12.2026]. */
    private Rennablage rennablage;

    /**
     * Die Rennen in Altfurt - NUR BEIM START gelesen, Strecken, Belohnungen und die geplanten
     * Bootsrennen. Ab Werk ohne Strecken: Die Bauseite traegt sie ein.
     */
    private Rennliste.Ergebnis rennliste;

    /** Die Rennleitung - wer gerade faehrt; gebaut in richteRennenEin. */
    private Rennleitung rennleitung;
    /** Die Bestenlisten-Tafeln an den Strecken - nur wenn eine Strecke eine tafel hat. */
    private Rennaushang rennaushang;
    private Leihgaben leihgaben;

    /** Der Mitfahrer der Rennen im Spielzeittakt - gebaut in richteRennenEin. */
    private Renntakt renntakt;

    /** Der Befehl /rennen - gebaut in richteRennenEin. */
    private RennBefehle rennBefehle;

    /** Wo Ziehung, Laeufe und Zahlungsmarken der Schnitzeljagd liegen [06.12.2026]. */
    private Jagdablage jagdablage;

    /** Wo die Grundsteuer Wochen und Schulden ablegt [06.12.2026, B1]. */
    private de.freimarken.kern.Steuerablage steuerablage;

    /** Wo die Bankfaecher liegen [07.12.2026, C3]. */
    private de.freimarken.kern.Bankfachablage bankfachablage;

    /** Wo die Marktwerbung liegt [07.12.2026, C4]. */
    private de.freimarken.kern.Werbeablage werbeablage;

    /** Die Marktwerbung - gebaut in richteWerbungEin; Menue und /markt-Block folgen. */
    private de.freimarken.kern.Werbebuch werbebuch;

    /** {@code /werbung} und der Marktvogt [07.12.2026, C4]. */
    private WerbungBefehle werbungBefehle;

    /** Der Werbeaushang im Kontor [C4] - nur, wenn die Bauseite einen Ort eingetragen hat. */
    private Werbeaushang werbeaushang;

    /** {@code /bankfach} und der Kaemmerer - gebaut in richteBankfachEin. */
    private BankfachBefehle bankfachBefehle;

    /**
     * Das Fachfenster beim Kaemmerer [J5] - geschlossen in onDisable nach Bahnen und
     * Faehigkeiten, vor allem anderen Abbau.
     */
    private Bankfachfenster bankfachfenster;

    /** Heimatpunkte, eigene Warps und gekaufte Plaetze [07.12.2026, E1]. */
    private de.freimarken.kern.Heimatablage heimatablage;

    /** Die freigeschalteten Verzierungsmuster des Schmieds [07.12.2026, E4]. */
    private de.freimarken.kern.Verzierungsablage verzierungsablage;

    /** Die Ausbaustufen der Freistaedte [07.12.2026, C1]. */
    private de.freimarken.kern.Ausbauablage ausbauablage;

    /** /zuhause und die eigenen Warps unter /warp. */
    private HeimatBefehle heimatBefehle;

    /** Bundesprojekte und ihre Spenden [07.12.2026, B2]. */
    private de.freimarken.kern.Bundesprojektablage bundesprojektablage;

    /** Der Abschnitt bundesprojekte: - NUR BEIM START gelesen, wie jagd. */
    private Bundesprojektliste.Ergebnis bundesprojektliste;

    /** Die Tafel der Spendenhalle - gebaut in richteSpendenhalleEin. */
    private Spendenaushang spendenaushang;

    /** /spenden und /bundesprojekt - gebaut in richteSpendenhalleEin. */
    private SpendenBefehle spendenBefehle;

    /** Spendenstock und Bossbar der Spendenhalle [B2 F1/F2] - gebaut in richteSpendenhalleEin. */
    private Spendenhalle spendenhalle;

    /** /schmied und die Theke [07.12.2026, C2] - gebaut in richteSchmiedEin. */
    private SchmiedBefehle schmiedBefehle;
    /** Die Spezialwerkzeuge [J5a/J6] - {@code null}, bis der Schmied steht. */
    private volatile de.freimarken.kern.Werkzeugbuch werkzeugbuch;

    /** Die Preistafel im Schmiedehof - gebaut in richteSchmiedEin. */
    private Schmiedaushang schmiedaushang;
    /** Die Tafel der Berufsstufen im Zunfthaus [J1-Rest]. */
    private Meisteraushang meisteraushang;

    /**
     * Die Grundsteuer - gebaut in richteSteuerEin, also in richteSpielzeitEin nach den
     * Freistaedten. {@code null}, wenn der Start davor abbrach.
     */
    private de.freimarken.kern.Steuerbuch steuerbuch;

    /**
     * Die Neukaufsperre fuer Buecher, die VOR richteSteuerEin entstehen [08.12.2026, E3]:
     * fragt bei jedem Kauf das Steuerbuch, sobald es steht. SteuersperreTafelTest haelt,
     * dass jedes Buch sie (oder das Steuerbuch) bekommt.
     */
    private final de.freimarken.kern.Steuersperre steuerweiche =
            de.freimarken.kern.Steuersperre.ueber(() -> steuerbuch);

    /** {@code /steuer} - gebaut in richteSteuerEin, angemeldet in registriereBefehle. */
    private SteuerBefehle steuerBefehle;

    /**
     * Die Schnitzeljagd in Altfurt - NUR BEIM START gelesen, Stationen, Aushang, Startschild
     * und Belohnungen. Ab Werk ohne Stationen: Die Bauseite traegt sie ein.
     */
    private Jagdliste.Ergebnis jagdliste;

    /** Die Aushangtafel am Markt - gebaut in richteJagdEin. */
    private Jagdaushang jagdaushang;

    /** Der Befehl /jagd - gebaut in richteJagdEin. */
    private JagdBefehle jagdBefehle;

    /**
     * Die Wache, die aus dem abgelegten Rang Rechte macht.
     *
     * <p>EIN Feld und kein Wert je Aufruf, weil Teil D sie rufen muss: Ein Aufstieg
     * zur Laufzeit wirkt erst, wenn jemand das Buendel neu vergibt. Ohne das waere
     * der Aufstieg eine Nachricht, der nichts folgt.
     */
    private Rangwache rangwache;

    /**
     * Der Lauf, der messen und heben kann - Schritt 12 Teil D.
     *
     * <p>EIN Feld und kein Wert je Aufruf, weil ihn zwei Stellen brauchen: die Rangwache
     * fuer den Takt und den Beitritt, und der Startbericht fuer die Nachstufung.
     */
    private Aufstiegslauf aufstiegslauf;
    /**
     * Welche Blockpositionen ein Spieler gesetzt hat - fuer Teil E.
     *
     * <p>Kein Halter wie {@link #wirtschaft}: Es gibt nichts zu tauschen. Die Marken
     * liegen im Chunk, also in der Weltdatei, und ein Neuladen der Einstellungen aendert
     * daran nichts.
     */
    private Blockmarken marken;
    /**
     * Welche Berufe es gibt - NUR BEIM START gelesen.
     *
     * <p>Kein Halter wie {@link #wirtschaft} und {@link #sprachstand}, und das ist kein
     * Versehen: An dieser Liste haengen die Vervollstaendigung von {@code /beruf}, die im
     * Befehlsbaum steckt und genau einmal angemeldet wird, und die ROLLE jedes Berufes,
     * mit der jede Zeile der Datenbank gelesen wird. Ein Neuladen koennte den Baum nicht
     * austauschen - also waere ein Halter ein Versprechen, das er nicht halten kann.
     * {@code /freimarken neuladen} sagt es in jeder Antwort.
     */
    private Berufsverzeichnis berufe;
    /** Zuhoerer UND Zeitgeber der Spielzeit. */
    private Spielzeitwache spielzeitwache;

    /**
     * Die Messstelle aus Teil G - ein Feld, weil der Bericht sie liest.
     *
     * <p>Anders als das {@link Spielzeitbuch}, das eine lokale Variable bleibt: Das Buch
     * halten die Wache und die Befehle, die Messstelle haelt ausserdem der Zweig
     * {@code /freimarken messstelle}, und der entsteht erst beim Anmelden der Befehle.
     */
    private Messstelle messstelle;
    /**
     * Zuhoerer UND Zeitgeber des Verdienens - der zweite wiederkehrende des Plugins.
     *
     * <p>Ein Feld, weil {@code onDisable} ihn abmelden und ein letztes Mal abrechnen
     * muss: Was im Arbeitsspeicher gesammelt ist, waere sonst verloren.
     */
    private Verdienstwache verdienstwache;

    /** Die Seehandelswerte [J44] - neuladbar; ohne Datei die Vorgabe (keine Haefen). */
    private volatile Seehandel.Werte seehandelwerte = Seehandel.Werte.VORGABE;

    /**
     * Richtet den Seehandel ein [J44]: Werte lesen, und alle zwei Sekunden jeden Spieler
     * im Kistenboot ansehen. Eine gelieferte Fahrt ist ein Verdienst-Ereignis.
     */
    private void richteSeehandelEin() {
        Seehandel.Ergebnis liste = Seehandel.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        seehandelwerte = liste.werte();
        Seehandel handel = new Seehandel(() -> seehandelwerte, this::weltschluessel);
        getServer().getScheduler().runTaskTimer(this, () -> {
            java.time.Instant jetzt = uhr.instant();
            for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) {
                java.util.UUID wer = p.getUniqueId();
                if (p.getVehicle() instanceof org.bukkit.entity.ChestBoat boot) {
                    int ladung = 0;
                    for (org.bukkit.inventory.ItemStack s : boot.getInventory().getContents()) {
                        if (s != null) {
                            ladung += s.getAmount();
                        }
                    }
                    org.bukkit.Location ort = boot.getLocation();
                    if (handel.beobachte(wer, p.getWorld().key().asString(), ort.getBlockX(),
                            ort.getBlockZ(), ladung, jetzt) != null) {
                        verdieneEreignis(wer, p, "seehandel");
                    }
                } else if (handel.faehrt(wer)) {
                    handel.vergiss(wer);
                }
            }
        }, 40L, 40L);
    }

    /** Uebernimmt seehandel: beim Neuladen [J44] - je geaendertem Wert eine Zeile. */
    private List<String> uebernimmSeehandel(
            org.bukkit.configuration.ConfigurationSection datei) {
        Seehandel.Ergebnis neu = Seehandel.ausKonfiguration(datei);
        neu.klagen().forEach(getLogger()::severe);
        List<String> zeilen = new ArrayList<>(Seehandel.neuladezeilen(seehandelwerte,
                neu.werte()));
        zeilen.addAll(neu.klagen());
        seehandelwerte = neu.werte();
        return zeilen;
    }

    /**
     * Ob die Ware eines Lieferauftrags als Vorrat zaehlt [J44-Behebung] - der Stuecktext
     * wird zum Material, die Liste {@code verdienst.vorrat} entscheidet (bei jedem Liefern
     * neu gefragt, also neuladbar).
     */
    private boolean istVorratsauftrag(String muster) {
        org.bukkit.inventory.ItemStack stueck = muster == null ? null : Ladenware.ausText(muster);
        return stueck != null && wirtschaft.werte().verdienst().istVorratsware(
                stueck.getType().getKey().getKey());
    }

    /**
     * Ein Verdienst-Ereignis [J44] an die Verdienstwache - ohne sie (Start ohne Berufe)
     * verdient niemand. Die EINE Stelle, durch die jeder Haken geht.
     */
    private void verdieneEreignis(java.util.UUID wer, org.bukkit.entity.Player da,
                                  String ereignis) {
        Verdienstwache wache = verdienstwache;
        if (wache != null && wer != null) {
            wache.verdieneEreignis(wer, da, ereignis);
        }
    }

    /**
     * Zuhoerer UND Zeitgeber des Blockbuchs - der dritte wiederkehrende des Plugins.
     *
     * <p>Ein Feld aus demselben Grund wie {@link #verdienstwache}: {@code onDisable} muss
     * ihn abmelden und den Stapel ein letztes Mal wegschreiben. Der haelt bis zu eine
     * Sekunde Spielgeschehen, und gerade die letzte Sekunde ist die, nach der jemand
     * fragt, wenn ein Server unerwartet herunterfaehrt.
     */
    private Blockwache blockwache;
    /**
     * Das Aufraeumen des Blockbuchs - Mitfahrer im Spielzeittakt.
     *
     * <p>Ein Feld, weil {@link #richteSpielzeitEin} es braucht und
     * {@link #richteBlockbuchEin} es baut - in dieser Reihenfolge. Es entsteht AUCH, wenn
     * das Buch nichts schreibt: Alte Zeilen muessen auch dann noch weggehen, sonst waeren
     * sie unloeschbar.
     */
    private Blockraeumung blockraeumung;
    /**
     * Das taegliche Leeren der Freien Truhe - Mitfahrer im Spielzeittakt.
     *
     * <p>Ein Feld aus demselben Grund wie {@link #blockraeumung}:
     * {@link #richteSpielzeitEin} braucht es, {@link #richteTruheEin} baut es - in dieser
     * Reihenfolge. Es entsteht AUCH ohne eingetragene Stelle: Alte Tageszeilen muessen
     * auch dann noch weggehen, sonst waeren sie unloeschbar.
     */
    private Truhenlauf truhenlauf;
    /**
     * Die Stellen der Freien Truhen - gehalten fuer {@link #pruefeFreieTruhen}.
     *
     * <p>Ein Feld, weil die Pruefung erst laufen kann, wenn die Shops gelesen sind, und
     * das ist zwei Startschritte spaeter. {@code null} nur, wenn der Start davor
     * abgebrochen ist.
     */
    private Truhenverzeichnis truhenstellen;
    /**
     * Die gelesenen Blockbuchwerte - fuer den Befehlszweig.
     *
     * <p>Ein Feld, weil {@link #registriereBefehle} sie braucht und das in einem
     * SPAETEREN Ereignis laeuft als {@link #richteBlockbuchEin}. Nie {@code null}: Jene
     * Methode setzt sie als erstes, auch wenn das Buch nichts schreibt - der Befehl muss
     * dann "ist abgeschaltet" sagen koennen, und dafuer braucht er die Werte.
     */
    private Blockbuchwerte blockbuchwerte = Blockbuchwerte.VORGABE;
    /** [R50 G50] Der Abschnitt blockbuch beim Start - das Neuladen sagt, wenn er abweicht. */
    private Map<String, Object> blockbuchstart = Map.of();

    /**
     * Was eine Rueckrollung hoechstens anfassen darf - Schritt 16c.
     *
     * <p>Ein eigenes Feld neben {@code blockbuchwerte} und nicht darin - die
     * Begruendung steht im Kopf von {@link Rueckweggrenzen}: Jene Werte fragt die
     * Wache bei jedem Blockereignis, diese liest ein Befehl.
     *
     * <p>Mit der Vorgabe vorbelegt und nicht mit {@code null}: Der Blockbuchzweig
     * entsteht im Befehlsereignis, und das kann vor dem ersten Neuladen liegen.
     * Ein {@code null} waere dort eine Ausnahme mitten im Befehl; die Vorgabe ist
     * die enge Richtung und darum harmlos.
     */
    private Rueckweggrenzen rueckweggrenzen = Rueckweggrenzen.VORGABE;
    private SpielzeitBefehle spielzeitBefehle;
    private Stadtgrenze grenze;
    /**
     * Was die Wirtschaft gerade kostet - die eine Zelle, die {@code /freimarken neuladen}
     * austauscht.
     *
     * <p>Jede Stelle, die mit Geld rechnet, haelt sie und fragt sie beim Gebrauch. Darin
     * liegt der ganze Trick: Ein neuer Wert erreicht jede Stelle, ohne dass ein Zuhoerer,
     * ein Zeitgeber, ein Befehl oder eine Verbindung neu gebaut wird.
     */
    private Wirtschaftsstand wirtschaft;
    /**
     * Was ein Spieler gerade liest - die zweite Zelle, die {@code /freimarken neuladen}
     * austauscht.
     *
     * <p>Dieselbe Form wie {@link #wirtschaft} und aus demselben Grund: Jede sendende
     * Stelle haelt {@link #sprache} als unveraenderliches Feld und fragt den Halter beim
     * Gebrauch. Ein neuer Wortlaut erreicht damit jede Stelle, ohne dass ein Zuhoerer, ein
     * Zeitgeber oder ein Befehl neu gebaut wird.
     */
    private Sprachstand sprachstand;
    /** Der eine Ausgang nach Adventure - haelt nur den Halter darueber. */
    private Sprache sprache;
    /**
     * Die Saetze, wie sie in der Jar stehen - der Rueckfall fuer jede Zeile, die der
     * Betreiber nicht geaendert hat.
     *
     * <p>Als Feld, weil {@code /freimarken neuladen} sie wieder braucht: Ohne sie waere
     * nach einem Neuladen nicht mehr zu sagen, welcher Satz ausgeliefert ist und welcher
     * aus der Datei kommt - und genau diese Unterscheidung traegt die Zusage, dass eine
     * Satzverbesserung aus einem Update einen laufenden Server erreicht.
     */
    private Sprachbuch ausgelieferteSaetze;
    private Besitzbuch buch;
    private ParzellenBefehle befehle;
    private WarpBefehle warpBefehle;
    private RueckwegBefehle rueckwegBefehle;
    private AnfragenBefehle anfragenBefehle;

    /** Der direkte Handel (Plan 7.3), gebaut in {@link #richteHandelEin}. */
    private HandelBefehle handelBefehle;
    private Handelsfenster handelsfenster;
    private Handelskasse handelskasse;
    private Handelsklaerung handelsklaerung;
    /** Die eine Stelle, durch die jeder Teleport laeuft - auch /freimarken parzelle. */
    private Reise reise;

    /**
     * Die Tore am Bundesmarkt - EIN Buch fuer Start, Torwache und {@code /portal}.
     *
     * <p>Ein Feld und nicht eine oertliche Veraenderliche: Es wird in drei
     * Abschnitten des Starts gebraucht (anlegen und lesen, gegen die Welten pruefen,
     * an die Bautenliste geben) und danach von der Torwache und vom Befehl. Zwei
     * Buecher waeren zwei Wahrheiten - und die eine davon wuerde nicht neu geladen.
     */
    private Torbuch torbuch;

    /** Die Wache am Tor - als Feld, damit {@code /portal} sie nach dem Stand fragt. */
    private Torwache torwache;

    /**
     * Der NAME der Ankunftswelt, wie er in {@code reisen.ankunftswelt} steht.
     *
     * <p>Als Feld, weil {@code /portal} ihn braucht und erst im
     * Befehlsereignis gebaut wird - lange nach {@code onEnable}. Der Name und
     * nicht die {@code World}: Das Torbuch fuehrt Weltnamen aus der
     * {@code config.yml}, nicht Schluesseltexte.
     */
    private String ankunftsweltName = "";
    private Aufwaermzeit aufwaermzeit;
    private boolean fluechtig;
    /**
     * Alle gebauten Welten unter ihrem Namen.
     *
     * <p>Nicht nur die Markstadt: Vorgenerierung und Reisen betreffen jede Welt, und ein
     * zweites Mal {@code getWorld} zu fragen hiesse, den Schluessel noch einmal
     * zusammenzusetzen - zwei Angaben, die auseinanderlaufen koennen.
     */
    private final Map<String, World> welten = new LinkedHashMap<>();

    /** Die Eintraege aus der Datei, unter demselben Namen wie {@link #welten}. */
    private final Map<String, Weltangabe> angaben = new LinkedHashMap<>();

    /**
     * Der Filter, der Gutscheincodes aus dem Serverprotokoll haelt - angehaengt als
     * Erstes in {@link #onEnable}, abgenommen als Letztes in {@link #onDisable}.
     */
    private Befehlsfilter befehlsfilter;

    // Felder der Bahnen [08.12.2026, R0] - je Bahn ueber ihrem Anker.
    /**
     * Die Laeufe der Pfeil-, Flug- und Reitspur [08.12.2026, E7] - gebaut in
     * richteSpurenEin, gestoppt in beendeBahnA; null davor und danach.
     */
    private org.bukkit.scheduler.BukkitTask spurtaktLauf;

    /** Siehe {@link #spurtaktLauf}. */
    private org.bukkit.scheduler.BukkitTask pfeilwacheLauf;

    /**
     * Die Hand der Spuren - DIESELBE wie die der Laufspur (Tafel 31ev: eine Hand), gesetzt in
     * richteSpielzeitEin und damit NACH richteBahnAEin; bis dahin zeichnet kein Takt.
     */
    private Effekthand spurhand;

    /** DIE WAPPENROLLE [08.12.2026, E6, J6] - gebaut in richteBahnAEin; null bis dahin. */
    private volatile de.freimarken.kern.Wappenbuch wappenbuch;
    /** Die Werte der Wappenrolle - beim Start und bei jedem Neuladen neu. */
    private volatile de.freimarken.kern.Wappenwerte wappenwerte =
            de.freimarken.kern.Wappenwerte.VORGABE;

    /** Das Recht am Wappenmeister [09.12.2026, A6] - in der plugin.yml fuer jeden. */
    static final String WAPPEN_RECHT = "freimarken.wappen";
    /** DAS AUFTRAGSBRETT [09.12.2026, E8, A9] - gebaut in richteBahnAEin; null bis dahin. */
    private volatile de.freimarken.kern.Auftragsbuch auftragsbuch;
    /** Die Werte des Auftragsbretts aus auftraege: - Start und Neuladen [A10]. */
    private volatile de.freimarken.kern.Auftragswerte auftragswerte =
            de.freimarken.kern.Auftragswerte.VORGABE;
    /** Der Ablauf-Lauf des Auftragsbretts - ein EIGENER Takt, beendet in beendeBahnA. */
    private org.bukkit.scheduler.BukkitTask auftragTaktLauf;
    /** Das Recht am Kontorschreiber [A9] - in der plugin.yml fuer jeden. */
    static final String AUFTRAG_RECHT = "freimarken.auftrag";
    /**
     * Ein Satz an einen anwesenden Spieler fuer das Auftragsbrett [A10, A21] - EINE Stelle fuer
     * Kontorschreiber und /auftrag; {@code false}: nicht da, die Marke bleibt fuer den Beitritt.
     */
    private final Auftragmenue.Bote auftragBote = (wer, satz, einsatz) -> {
        org.bukkit.entity.Player da = getServer().getPlayer(wer);
        if (da == null || !da.isOnline()) {
            return false;
        }
        this.sprache.bau(satz, 1L, einsatz).forEach(da::sendMessage);
        return true;
    };
    /** Die Stufen der Stiftertafel [A23] - beim Start und beim Neuladen gelesen. */
    private volatile java.util.List<String> stiftertafelStufen = Stiftertafel.STUFEN_VORGABE;
    /** Die Stiftertafel in der Spendenhalle [A23, A8] - null ohne Ort oder Welt. */
    private Stiftertafel stiftertafel;
    /** Der Verteiler auf dem Ankunftsfeld der Freistaedte [E43n] - null ohne Ort oder Welt. */
    private Verteiler verteiler;
    /** Die Auftragstafel am Kontorschreiber [A27] - null ohne Ort, Welt oder Brett. */
    private volatile Auftragstafel auftragstafel;
    /** auftraege.tafel-zeilen [A27] - beim Start und beim Neuladen gelesen. */
    private volatile int auftragstafelZeilen = Auftragstafel.ZEILEN_VORGABE;
    /**
     * DIE VERBRAUCHSWARE [10.12.2026, A31, A7 Stufe 2] - gebaut in richteVorratEin
     * (richteBahnAEin); null bis dahin. Menue und /vorrat fragen sie beim Gebrauch.
     */
    private volatile de.freimarken.kern.Vorratskauf vorratskauf;
    /** vorrat: [A31] - beim Start und beim Neuladen (uebernimmBahnA) gelesen. */
    private volatile de.freimarken.kern.Vorratswerte vorratswerte =
            de.freimarken.kern.Vorratswerte.VORGABE;
    /** Die Buendnisse [A39] - gebaut in richteBuendnisseEin, null ohne Freistaedte. */
    private volatile de.freimarken.kern.Buendnisbuch buendnisbuch;
    private volatile de.freimarken.kern.Buendniswerte buendniswerte =
            de.freimarken.kern.Buendniswerte.VORGABE;
    /** {@code /buendnis} und der Buendnis-Chat [A39]. */
    private BuendnisBefehle buendnisBefehle;
    // BAHN-A-FELDER: neue Eintraege direkt UEBER dieser Zeile
    /** DIE HAUSMIETE [08.12.2026, D1] - gebaut in richteBahnBEin; null bis dahin. */
    private volatile de.freimarken.kern.Hausbuch hausbuch;
    /** Die Spielwerte der Hausmiete - beim Start und bei jedem Neuladen neu. */
    private volatile de.freimarken.kern.Hauswerte hauswerte =
            de.freimarken.kern.Hauswerte.VORGABE;
    /** Die Haeuser - NUR BEIM START gelesen (Orte, kein Wert). */
    private volatile de.freimarken.kern.Hausverzeichnis hausverzeichnis =
            de.freimarken.kern.Hausverzeichnis.ohneHaeuser();
    /** {@code /haus} [08.12.2026, B2] - gebaut in richteHausmieteEin; null bis dahin. */
    private volatile HausBefehle hausBefehle;
    /** Der Hausschutz [B3] - gebaut in richteHausmieteEin; bis dahin nie zustaendig. */
    private volatile Hausschutz hausschutz;
    /**
     * DIE ORTSREGEL-KETTE [B3] - EIN Objekt fuer Schutzwache, Stadtfrieden und
     * Einrichtungswache. Gesetzt beim Bau der Schutzwache; bis dahin fragen die beiden
     * anderen sie spaet (nie zustaendig).
     */
    private volatile Schutzwache.Ortsregel ortsregeln;

    /** Der Abschnitt {@code ankunft} - NUR BEIM START gelesen [R61a]. */
    private Ankunftsliste ankunftsliste;

    /** Siehe {@link #ankunftsbau()}. */
    private Ankunftsbau ankunftsbau;

    /** Der Schutz der Ankunftshaeuser - und die Antwort, wo sie stehen [R61a]. */
    private Ankunftsschutz ankunftsschutz;
    /** Der Takt des Rueckbaus [B9] - eigener runTaskTimer; null ohne Innenausbau. */
    private volatile org.bukkit.scheduler.BukkitTask ausbauTakt;
    /** Der eine Schreibfaden des Rueckbau-Journals [B9] - null ohne Innenausbau. */
    private volatile java.util.concurrent.ExecutorService ausbauSchreiber;
    /** Die Setzwache - gehalten fuer die Hausfrage [B12]; null ohne Marken. */
    private Setzwache setzwache;
    /** Die Heirat [11.12.2026, B39] - gebaut in richteHeiratEin; null bis dahin. */
    private volatile HeiratBefehle heiratBefehle;
    /** Die Werte der Heirat [B39] - Vorgabe, bis heirat: gelesen ist. */
    private volatile de.freimarken.kern.Ehewerte ehewerte = de.freimarken.kern.Ehewerte.VORGABE;
    // BAHN-B-FELDER: neue Eintraege direkt UEBER dieser Zeile
    /** Die Mitgliedsrechte [08.12.2026, Teil 8 M1] - gesetzt in richteBahnCEin. */
    private de.freimarken.kern.Mitgliedsablage mitgliedsablage;
    /** Die Stufennamen aus mitgliedschaft.stufen - neu bei /freimarken neuladen. */
    private volatile List<String> mitgliedsstufen = List.of();
    /** Der Konsolenzweig /freimarken mitglied - null, bis richteBahnCEin lief. */
    private BundBefehle.Mitgliedszweig mitgliedszweig;
    /** mitgliedschaft.erinnerung-tage [Teil 8 M2] - neu bei /freimarken neuladen. */
    private volatile int mitgliedErinnerungTage = Mitgliedschaftsliste.ERINNERUNG_VORGABE;
    /** Die Mitgliedsrechte der Anwesenden - die dritte Quelle der Rangwache [M2]. */
    private Mitgliederstand mitgliederstand;
    /** Die Ankunftswache - fuer das Heimholen beim Ablauf [M2]; null ohne Ankunftswelt. */
    private volatile Ankunftswache ankunftswache;
    /**
     * Die Stallwerte [C3, C5] - aus stall: beim Start und bei jedem Neuladen
     * (uebernimmStall); das Stallbuch und das Menue fragen sie je Tat.
     */
    private volatile de.freimarken.kern.Pferdewerte pferdewerte =
            de.freimarken.kern.Pferdewerte.VORGABE;
    /** Der Stall [Teil 7 D5, C3] - null, bis richteBahnCEin lief. Bedient beim Stallmeister. */
    private de.freimarken.kern.Stallbuch stallbuch;
    /**
     * Der gerufene Begleiter [09.12.2026, C7] - null, bis richteBahnCEin lief. Erscheinen
     * nur ueber rufe, Verschwinden nur ueber heim; alle Riegel stehen dort.
     */
    private Begleiterwache begleiterwache;
    /** Abklingzeit nach Ruf und Tod in Sekunden [C7] - aus stall.rufen (uebernimmStall, C8). */
    private volatile long rufAbklingzeitSekunden = 120;
    /** Preis, Abklingzeit und Welten des Rufens [C8] - Vorgabe bis die Stallliste liest. */
    private volatile Begleiterwache.Rufwerte rufwerte = Begleiterwache.Rufwerte.VORGABE;
    /** {@code /pferd rufen|heim} [C8] - null, bis richteBahnCEin lief. */
    private volatile PferdBefehle pferdBefehle;
    /** Die Stufen mit Leihe und Abzeichen [C11] - neu bei /freimarken neuladen. */
    private volatile de.freimarken.kern.Mitgliedswerte mitgliedswerte =
            de.freimarken.kern.Mitgliedswerte.VORGABE;
    /**
     * Die Mitgliedseinstellungen [C12]: Abzeichen an/aus, Tafel an/aus - null, bis
     * richteBahnCEin lief (dann gilt ab Werk).
     */
    private volatile de.freimarken.kern.Mitgliedseinstellungsablage mitgliedseinstellungen;
    /** {@code /mitglied} [C12] - null, bis richteBahnCEin lief. */
    private volatile MitgliedBefehle mitgliedBefehle;
    /** {@code platzfeuerwerk:} [10.12.2026, C25] - beim Start und bei jedem Neuladen. */
    private volatile Platzfeuerwerk.Werte platzfeuerwerkwerte = Platzfeuerwerk.Werte.VORGABE;
    /** Wellen und Musik am Festplatz [C25] - null, bis richteBahnCEin lief. */
    private Platzfeuerwerk platzfeuerwerk;
    /** Der eigene Lauf des Platzfeuerwerks [C25] - beendet in beendeBahnC. */
    private org.bukkit.scheduler.BukkitTask platzfeuerwerkLauf;
    /** Die Fertigkeiten [11.12.2026, C39] - gelesen beim Start und beim Neuladen. */
    private volatile de.freimarken.kern.Fertigkeitswerte fertigkeitswerte =
            de.freimarken.kern.Fertigkeitswerte.VORGABE;
    /** Die Fertigkeitswache [C39] - null, bis richteBahnCEin lief. */
    private Fertigkeitswache fertigkeitswache;
    /** Der Schreibtakt der Fertigkeiten [C39] - beendet in beendeBahnC. */
    private BukkitTask fertigkeitenLauf;
    /** Die Ablage der Erfahrung und der Kurve [C39, J42] - null, bis richteFertigkeitenEin lief. */
    private de.freimarken.kern.Fertigkeitsablage fertigkeitsablage;
    // BAHN-C-FELDER: neue Eintraege direkt UEBER dieser Zeile
    /** Die Werte der Gedenktafeln [09.12.2026, D2, D11] - die Plaetze nur vom Start. */
    private volatile de.freimarken.kern.Gedenkwerte gedenkwerte =
            de.freimarken.kern.Gedenkwerte.VORGABE;
    /** Das Gedenkbuch [D11] - null, bis richteBahnDEin lief. */
    private de.freimarken.kern.Gedenkbuch gedenkbuch;
    /** Die Gedenktafel am Ort [D12] - null, bis richteBahnDEin lief. */
    private Gedenktafel gedenktafel;
    /** Die Werbebremse im Spiel [D40] - null, bis richteSpielzeitEin lief. */
    private volatile Adresswache adresswache;
    /** Die Zweitkonten-Erkennung [D40] - null, bis richteSpielzeitEin lief. */
    private Zweitkontenwache zweitkontenwache;
    /** Die Adressablage [D40] - beim ersten Gebrauch gebaut (siehe adressablage()). */
    private de.freimarken.kern.Adressablage adressablage;
    /** Das Salz fuer die Adresshashes [D40] - einmal gelesen oder erzeugt. */
    private byte[] zweitkontenSalz;
    // BAHN-D-FELDER: neue Eintraege direkt UEBER dieser Zeile
    /**
     * Die Befehle der Freistaedte [E12] - das zuletzt angemeldete Exemplar, fuer die Nahten
     * des Stadtmenues; null vor dem Anmelden.
     */
    private volatile FreistadtBefehle freistadtBefehle;
    /** Das Stadtmenue [E12] - null, bis richteBahnEEin lief. */
    private Stadtmenue stadtmenue;
    /** {@code ratsherr:} [E13] - beim Start und bei jedem Neuladen gelesen. */
    private volatile Ratsherrliste.Werte ratsherrwerte = Ratsherrliste.Werte.VORGABE;
    /** Die Wappenablage fuer das Ende des Stadtwappens [E14] - gesetzt in richteWappenEin. */
    private volatile de.freimarken.kern.Wappenablage stadtwappenAblage;
    /** Die Ratsherren-Orte je Stadt [E15] - im Speicher; nur beim Start gelesen. */
    private volatile de.freimarken.kern.Ratsherrorte ratsherrorte =
            de.freimarken.kern.Ratsherrorte.leer();
    /** {@code stadtfest:} [E17] - beim Start und bei jedem Neuladen gelesen. */
    private volatile de.freimarken.kern.Festwerte festwerte =
            de.freimarken.kern.Festwerte.VORGABE;
    /** Das Festbuch [E17] - null, bis richteFestEin lief. */
    private volatile de.freimarken.kern.Festbuch festbuch;
    /** Der Takt des Stadtfests [E18] - eigener runTaskTimer; null ohne Festbuch. */
    private org.bukkit.scheduler.BukkitTask festTaktLauf;
    /** Die Leiste zum Stadtfest [E21] - am Festtakt; null ohne Festbuch. */
    private Festleiste festleiste;
    /** Die Drossel der Fest-Ansagen [E25] - fuer den Hinweis an den Bucher [E27]; null ohne Takt. */
    private Festdrossel festdrossel;
    /** Die Ablage der Stadtfeste - fuer den Hinweis an den Stadtbesitzer [Abschluss 34]. */
    private de.freimarken.kern.Festablage festablage;
    /** Der Kampfmerker [C17] - Feld seit E40, damit der Drachenflug ihn fragt. */
    private Kampfmerker kampfmerker;
    /** Die Werte der Drachenfluege [E40] - beim Neuladen ersetzt. */
    private volatile de.freimarken.kern.Drachenwerte drachenwerte =
            de.freimarken.kern.Drachenwerte.VORGABE;
    /** Der Flug selbst [E40] - null ohne Ortsmenues. */
    private Drachenflug drachenflug;
    /** Der Takt der Drachenfluege [E40]. */
    private org.bukkit.scheduler.BukkitTask drachenTakt;
    // BAHN-E-FELDER: neue Eintraege direkt UEBER dieser Zeile
    /** Die Gegner [12.12.2026, Q45] - gegner.yml, Gegnerbuch und Gegnerwache. */
    private Gegnerwerk gegnerwerk;
    /** Die Gegnerwache [Q45] - Takt, Erscheinen, Kampf; in onDisable beendet. */
    private Gegnerwache gegnerwache;
    /**
     * Der Wochenbeste Bezwinger [B48] - gebaut in richteGegnerEin(), das VOR dem Bau der
     * Spielzeitwache laeuft; aufgenommen wird er gleich nach deren Bau. null ohne Gegnerbuch.
     */
    private Bezwingertakt bezwingertakt;
    // BAHN-Q45-FELDER: neue Eintraege direkt UEBER dieser Zeile
    // BAHN-V45-FELDER [13.12.2026]: die Hochwald-Sicherung (Plan 8.2).
    /** {@code hochwald.sicherung} - beim Neuladen ersetzt, die Feldgroesse bleibt. */
    private volatile de.freimarken.kern.Hochwaldwerte hochwaldwerte =
            de.freimarken.kern.Hochwaldwerte.VORGABE;
    /** Die Welt der Sicherungen, wie sie beim Start gelesen wurde. */
    private String hochwaldweltName = Hochwaldliste.VORGABE_WELT;
    /** Die Ortsregel der Sicherungen - null ohne Hochwald. */
    private Hochwaldwache hochwaldwache;
    /** {@code /hochwald} - immer gebaut, ohne Welt sagt er es. */
    private HochwaldBefehle hochwaldBefehle;
    // BAHN-V45-FELDER-ENDE
    // RUNDE 49 [13.12.2026, N49] - die Felder. Je Bahn UEBER ihrem Anker; die Zeilen
    // zwischen zwei Ankern fasst keine Bahn an.
    /**
     * Der Farmschutz [R49 Plan 2.2] - die Fassade, die alle Wachen fragen; nie null.
     * Bahn C FUELLT sie (gib-Methoden) und ersetzt sie nie: Wer sie frueher bekam
     * (Verdienst, Blockbuch, Gegner), fragte sonst weiter das Geruest. Geruest N49:
     * antwortet so, dass alles wie vor R49 laeuft.
     */
    private final Farmschutz farmschutz = new Farmschutz();
    /**
     * Der Elite-Haken [R49] - Bahn F setzt ihn, Bahn G fragt ihn beim GEBRAUCH
     * ({@code () -> elitehaken}). Bis F: {@link Elitehaken#KEINER}, tut nichts.
     */
    private volatile Elitehaken elitehaken = Elitehaken.KEINER;
    //
    // Bahn A - Vanilla-Kern und Dateien (gegner.yml: Stufe vanilla, Takt, Toepfe, Titel).
    //
    // BAHN-A-R49: Felder direkt UEBER dieser Zeile
    //
    // Bahn B - Weltschutz (Weltwache, Hochwaldwache, Ortsfiguren, Spielregeln je Welt).
    //
    /** [R49 Bahn B] weltschutz: Besitzschutz und Spielregeln je Welt - neuladbar. */
    private volatile Weltschutzliste.Werte weltschutzwerte = Weltschutzliste.Werte.VORGABE;
    /** [R49 Bahn B] Die zuletzt geschriebenen Spielregeln je Welt - fuer den Bericht. */
    private volatile List<String> weltschutzgeschrieben = List.of();
    // BAHN-B-R49: Felder direkt UEBER dieser Zeile
    //
    // Bahn C - Farmschutz-Kern und Ertrag (die Fassade farmschutz, Verdienst, Blockbuch).
    //
    // BAHN-C-R49: Felder direkt UEBER dieser Zeile
    //
    // Bahn D - Farmschutz Entstehen und Dorf (Farmwesenwache, Dorfwache).
    //
    /**
     * Die Farmwesenwache [13.12.2026, R49 Bahn D]: Entstehen, Boden, Spawner, Kreischer,
     * Schur, Piglin. Entsteht in {@code richteFarmwesenEin}; vor dem Anmelden und nach dem
     * Beenden {@code null}.
     */
    private volatile Farmwesenwache farmwesenwache;
    /** Die Dorfwache [R49 D]: Zucht, Rabatt, Nachschub, Neuwurf, Handel, Heilen. */
    private volatile Dorfwache dorfwache;
    /** {@code farmschutz.entstehen/spawner/waerter} [R49 D] - neuladbar. */
    private volatile Farmentstehwerte farmentstehwerte = Farmentstehwerte.VORGABE;
    /** {@code farmschutz.dorf} [R49 D] - neuladbar. */
    private volatile Dorfwerte dorfwerte = Dorfwerte.VORGABE;
    // BAHN-D-R49: Felder direkt UEBER dieser Zeile
    //
    // Bahn E - Farmschutz Pflanzen (Pflanzenwache).
    //
    /**
     * DIE PFLANZENWACHE [13.12.2026, R49 E]: Kolben, Wasser, Spender und Bauern ernten
     * nicht. Gebaut beim Start; Beenden und Neuladen pruefen auf {@code null}.
     */
    private volatile Pflanzenwache pflanzenwache;
    // BAHN-E-R49: Felder direkt UEBER dieser Zeile
    //
    // Bahn F - Vanilla-Laufzeit (Bosse in der Gegnerwache, Drachenwache, Elitehaken).
    //
    /** [R49 F] Der Drachenabend - null, bis richteVanillaEin lief. */
    private Drachenwache drachenwache;
    /** [R49b F49c] Die Monument-Zeile im Startbericht - einmal je Welt und Lauf gefragt. */
    private final Monumentzeile monumentzeile = new Monumentzeile();
    // BAHN-F-R49: Felder direkt UEBER dieser Zeile
    //
    // Bahn G - Ueberfaelle (Ueberfallwache, Ueberfallseite).
    //
    /**
     * Die Ueberfallwache [13.12.2026, R49 G]: Ort, Abweisung mit Flasche, Blockriegel,
     * Beitrag, Dorfretter. Entsteht in {@code richteUeberfallEin}; vorher und nach dem
     * Beenden {@code null}.
     */
    private volatile Ueberfallwache ueberfallwache;
    /**
     * Die Seite "Ueberfaelle" [R49b G49b]: an der Jaeger-Figur und im Chat ({@code /ueberfall},
     * der Rueckfall). Entsteht in {@code richteUeberfallEin}.
     */
    private volatile Ueberfallseite ueberfallseite;
    // BAHN-G-R49: Felder direkt UEBER dieser Zeile
    //
    // Bahn H - Spielzeit-Sicherung (Zwischenstand der Spielzeit).
    //
    /** Der Zwischenstand der Spielzeit [13.12.2026, H49] - null ohne Datenbank oder bei 0. */
    private Spielzeitnebenzug spielzeitnebenzug;
    /** Der beim Start gelesene Abstand in Minuten [H49] - -1, solange nichts gelesen ist. */
    private long zwischenstandMinuten = -1L;
    /** Die Zeile des Startberichts [H49] - null, solange nichts eingerichtet ist. */
    private String zwischenstandBericht;
    // BAHN-H-R49: Felder direkt UEBER dieser Zeile
    /** {@code chunkgrenzen:} [11.12.2026, F40] - beim Start und bei jedem Neuladen. */
    private volatile Chunkgrenze.Werte chunkgrenzwerte = Chunkgrenze.Werte.VORGABE;

    @Override
    public void onEnable() {
        // ALS ERSTES der Befehlsfilter [Plan 12b.7]: Paper schreibt jede Befehlszeile
        // samt Gutscheincode in Konsole und latest.log, bevor ein Befehl laeuft. Er
        // haengt an der Wurzel des Protokolls und deckt damit jeden Appender.
        if (org.apache.logging.log4j.LogManager.getContext(false)
                instanceof org.apache.logging.log4j.core.LoggerContext protokoll) {
            befehlsfilter = Befehlsfilter.haengeAn(protokoll);
        } else {
            getLogger().severe("Der Befehlsfilter laesst sich nicht anhaengen - das"
                    + " Protokoll laeuft nicht ueber log4j-core. Ein Gutscheincode, den"
                    + " ein Spieler tippt, kann dann im Klartext im Serverprotokoll"
                    + " stehen.");
        }
        // DIE RESTE EINES ABSTURZES, so frueh es geht [Plan 15 Zeile 18a, R2, K5-G4]: Unsere
        // Teams stehen in der scoreboard.dat. Jeder Abbruch weiter unten liesse sie sonst
        // stehen - und wird das Plugin danach entfernt, fegt sie niemand mehr. Gefegt wird
        // nur das enge Muster. Ein Fehler hier haelt den Start nicht auf: Es geht um Titel,
        // nicht um Geld.
        namensschild = new Namensschild(
                () -> getServer().getScoreboardManager().getMainScoreboard(), getLogger());
        try {
            getLogger().info("Kosmetik am Namen: " + namensschild.fegeReste() + " Team(s)"
                    + " aus einem frueheren Lauf weggeraeumt.");
        } catch (RuntimeException | LinkageError fehler) {
            getLogger().severe("Kosmetik am Namen: Die Teams eines frueheren Laufs liessen"
                    + " sich nicht wegfegen - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Teams mit fmk_ und einem Spielernamen"
                    + " koennen in der scoreboard.dat stehen; der naechste Start versucht"
                    + " es erneut.");
        }
        saveDefaultConfig();

        // Die Saetze, bevor irgendetwas sendet. Zwei Dateien, und der Grund ist gemessen:
        // sprache-vorlage.yml wird bei JEDEM Start neu geschrieben und ist vollstaendig,
        // sprache.yml wird einmal LEER angelegt und enthaelt nur, was der Betreiber
        // geaendert hat. Ohne diese Teilung friert die erste vorhandene Datei alle Saetze
        // ein - saveResource ueberschreibt eine vorhandene Datei nie, und
        // Wirtschaftsliste.nenneFehlende hat am 02.11.2026 gemessen, dass auf dem
        // Probeserver 16 von 42 Schluesseln fehlten und trotzdem wirkten. Mit
        // vollstaendig ausgelieferter Datei erreichte eine Satzverbesserung einen
        // laufenden Server nie.
        Vorgabeabgleich.merkeAlteVorgaben(this);
        Sprachliste.schreibeVorlage(this);
        Sprachliste.legeEigeneAn(this);
        // tore.yml HIER und nicht spaeter: Die Bautenliste bekommt weiter unten die
        // Quader aller Tore, damit kein Platzhalterbau einen Durchgang zumauert.
        // Laeuft dieser Leser erst danach, prueft sie gegen eine leere Torliste -
        // und der Fehler faellt erst beim naechsten Start auf, als Mauer.
        //
        // Nur die FORM wird hier beklagt. Ob ein Tor in eine Welt fuehrt, die es
        // gibt, weiss erst die Weltenliste - diese Pruefung steht darum dort, wo
        // beide Quellen beisammen sind.
        if (!new java.io.File(getDataFolder(), Torbuch.DATEI).isFile()) {
            saveResource(Torbuch.DATEI, false);
        }
        torbuch = new Torbuch(new java.io.File(getDataFolder(), Torbuch.DATEI));
        torbuch.lade().forEach(getLogger()::severe);
        try {
            ausgelieferteSaetze = Sprachliste.ausDemJar();
        } catch (RuntimeException bauunfall) {
            // Die EINE Stelle, an der ein Sprachfehler den Start verhindert. Ohne die
            // Vorlage gibt es keinen einzigen Satz, und ein Plugin, das stumm in den Chat
            // sendet, ist schlimmer als eines, das nicht laeuft. Das ist kein
            // Betriebsfall, sondern eine unvollstaendige Jar - dagegen steht VorlageTest,
            // die beim Bauen rot wird.
            getLogger().severe("Freimarken bleibt aus: " + bauunfall.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        var worte = lieseSprache();
        worte.klagen().forEach(getLogger()::severe);
        worte.bericht().forEach(getLogger()::info);
        // Eine Klage laesst buch() auf null - dann gelten die ausgelieferten Saetze, und
        // der Server laeuft. Anders als bei der config.yml, und aus derselben Ueberlegung
        // wie dort: Dort geht es um Geld, und zu billig verkaufte Flaeche liegt binnen
        // Minuten als Mark auf vielen Konten. Ein heimlich ausgeliefertes Wort kostet ein
        // Wort.
        sprachstand = new Sprachstand(
                worte.buch() != null ? worte.buch() : ausgelieferteSaetze);
        sprache = new Sprache(sprachstand);

        // Die DATEI, bevor ein einziger Pfad daraus gelesen wird. getConfig() meldet
        // einen Lesefehler nicht: Bei kaputtem YAML liefert es eine leere Konfiguration
        // mit den Vorgaben aus der Jar, und jeder Pfad liest dann brav den
        // ausgelieferten Wert. Ein Start mit heimlich ausgelieferten Preisen ist der
        // teuerste aller Fehlstarts, denn er macht Mark; ein Start, der ausbleibt,
        // kostet eine Pause.
        String lesefehler = Wirtschaftsliste.lesefehler(getDataFolder());
        if (lesefehler != null) {
            getLogger().severe("Freimarken bleibt aus: " + lesefehler);
            getLogger().severe("Sonst gelten lautlos die ausgelieferten Werte - mit"
                    + " 25000 statt eines eingetragenen hoeheren Grundpreises waere jede"
                    + " Parzelle zu billig, und zu billig verkaufte Flaeche liegt binnen"
                    + " Minuten als Mark auf vielen Konten. Lieber kein Parzellensystem"
                    + " als ein falsch bepreistes.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Die BERUFE vor den Wirtschaftswerten, und das ist keine Geschmacksfrage:
        // Deren Platzzahlen werden gegen die Liste geprueft - wer drei Grundberufe
        // erlaubt und zwei eintraegt, verspricht einen Platz, den niemand fuellen kann.
        // Geprueft wird gegen die LAUFENDE Liste, und das ist beim Start dieselbe.
        var berufsliste = Berufsliste.listeAus(
                getConfig().getConfigurationSection(Berufswerte.PFAD_LISTE));
        berufsliste.klagen().forEach(getLogger()::severe);
        berufe = berufsliste.verzeichnis();
        if (berufe.berufe().isEmpty()) {
            // Wie bei einer fehlenden Markstadt: Ohne Berufe hat /beruf nichts zu tun,
            // und Teil E haette keine Grundlage. Lieber kein Berufssystem als eines, das
            // einen leeren Zunftsaal zeigt.
            getLogger().severe("Freimarken bleibt aus: Es gibt keinen einzigen brauchbaren"
                    + " Beruf in " + Berufswerte.PFAD_LISTE + ". Die Klagen darueber"
                    + " stehen in den Zeilen davor.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        String ohneWort = ersterBerufOhneWort();
        if (ohneWort != null) {
            // BEIM START und nicht beim ersten /beruf: Sonst faellt es mitten im Spiel
            // auf, und zwar als Ausnahme im Chat eines Spielers.
            getLogger().severe("Freimarken bleibt aus: Zum Beruf \"" + ohneWort + "\" gibt"
                    + " es kein Wort. In der Sprachdatei fehlt die Zeile "
                    + new Berufsname(ohneWort).pfad() + " - sprache-vorlage.yml zeigt, wie"
                    + " sie aussieht. Lieber ein verweigerter Start als ein Zunfthaus, in"
                    + " dem \"" + ohneWort + "\" steht.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getLogger().info("Berufe: " + berufe.anzahlDerRolle(false) + " Grundberufe und "
                + berufe.anzahlDerRolle(true) + " Spezialisierungen - "
                + String.join(", ", berufe.berufe()) + ". NUR BEIM START gelesen.");

        // Die Wirtschaftswerte vor der Ablage: Das Lesen ist reine Dateiarbeit und
        // braucht weder Datenbank noch Welt - und das Startguthaben steckt darin, das die
        // Kasse zum Bauen braucht. Die Reihenfolge "Ablage vor den Welten" bleibt davon
        // unberuehrt; die Begruendung unten gilt weiter.
        var werte = lieseWirtschaft();
        werte.klagen().forEach(getLogger()::severe);
        werte.bericht().forEach(getLogger()::info);
        wirtschaft = new Wirtschaftsstand(werte.werte());
        // Was GILT, sagt der Aufrufer - der Leser kennt nur die Datei. Beim Neuladen
        // uebernimmt uebernimm() diesen Wert nicht und sagt es dort selbst.
        getLogger().info("Startguthaben " + wirtschaft.werte().startguthaben()
                + " Mark - friert bei der Eroeffnung eines Kontos ein.");
        // Die einzige Schranke gegen eine Zone, die gueltig und trotzdem falsch ist: UTC
        // statt Europe/Berlin klagt nirgends, verschiebt die Tagesgrenze aber um eine
        // Stunde. Wer hier bei Nachmittagslicht "00:00 Ortszeit = 00:00 UTC" liest, sieht
        // den Fehler. Die Zeile steht HIER und nicht in Wirtschaftsliste.bericht(): Jener
        // Leser kennt nur die Datei, und die Zone ist nicht neuladbar - beim Neuladen
        // nennte er die Zone aus der Datei und nicht die, die gilt.
        getLogger().info(Tagesgrenze.tageswechselText(uhr.instant(),
                wirtschaft.werte().zeit().zone()));

        // Die Ablage ZUERST. Andersherum stand die Markstadt schon geladen da, wenn
        // sich das Plugin wegen einer unerreichbaren Datenbank abschaltet - mit ihr eine
        // Welt voller Parzellen und ohne jede Schutzwache, denn die wird erst weiter unten
        // angemeldet. Wer zuletzt dort ausgeloggt war, erschiene beim Einloggen genau dort
        // und duerfte ueberall bauen. Jetzt entsteht im Fehlerfall gar keine Welt.
        if (!richteAblageEin(wirtschaft.werte().startguthaben())) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Welten aus der Liste, nicht aus dem Quelltext (Plan 4.2). Die Klagen zuerst
        // und einzeln: Wer eine Welt falsch eingetragen hat, soll genau lesen, welche und
        // warum - die uebrigen entstehen trotzdem.
        String ankunftswelt = getConfig()
                .getString("reisen.ankunftswelt", ANKUNFTSWELT_VORGABE).trim();
        // Fuer /portal gemerkt: Jener Befehl wird erst im Befehlsereignis gebaut
        // und kann diese oertliche Veraenderliche dann nicht mehr sehen.
        ankunftsweltName = ankunftswelt;
        // Der Name der Freistaedtewelt VOR dem Lesen der Welten: Weltenliste bindet
        // die Art an ihn, genau wie beim Raster an den Markstadtnamen.
        freistadtwelt = Freistadtliste.ausKonfiguration(getConfig()).welt();
        // Derselbe Griff fuer die Inselwelt, und aus demselben Grund: Weltenliste bindet
        // art: inseln an diesen Namen.
        // NUR der Weltname, und Klagen bleiben hier stumm: Dieselbe Datei liest
        // Wirtschaftsliste noch einmal und beklagt dort, was nicht stimmt. Zweimal
        // dieselbe Klage im Startprotokoll sieht nach zwei Fehlern aus.
        inselwelt = Inselliste.ausKonfiguration(getConfig()).welt();
        // Und derselbe Griff fuer Wolkenwerder [Schritt 11].
        wolkenwelt = Wolkenliste.ausKonfiguration(getConfig()).welt();
        var liste = Weltenliste.ausKonfiguration(
                getConfig().getConfigurationSection("welten"), MARKSTADT,
                freistadtwelt, inselwelt, wolkenwelt);
        liste.klagen().forEach(getLogger()::severe);
        // Die Tore gegen die Welten - erst hier liegen beide vor. Die Kante kommt
        // aus der ANGABE der Ankunftswelt und nicht aus der geladenen Welt: Diese
        // Pruefung faengt den Vertipper in der Datei, und die Datei ist, was der
        // Betreiber aendert.
        torbuch.pruefeUndVerwirf(ankunftswelt,
                        liste.welten().stream().map(Weltangabe::name)
                                .collect(java.util.stream.Collectors.toSet()),
                        liste.welten().stream()
                                .filter(w -> w.name().equals(ankunftswelt))
                                .map(Weltangabe::kante).findFirst().orElse(null))
                .forEach(getLogger()::severe);
        // Gegen die Rangleiter und nicht beim Lesen der Welten: Dort liegt die Leiter
        // nicht vor. Eine erfundene Stufe sperrt die Welt fuer JEDEN, und im Spiel
        // sieht das aus wie eine kaputte Welt - darum severe und nicht warning.
        Zutrittsregel.unbekannteStufen(liste.welten(), wirtschaft.werte().raenge())
                .forEach(getLogger()::severe);
        // Und WAS gilt - nicht nur, was falsch ist: Eine gesperrte Welt sieht im
        // Spiel aus wie eine kaputte, und diese Zeile ist die Antwort darauf.
        Zutrittsregel.bericht(liste.welten()).forEach(getLogger()::info);
        // Weltumzug [U44]: ein Ordner unter dem frueheren Namen der Stadt wird VOR dem Bau
        // umbenannt, nicht neu erzeugt - die Welt behaelt so ihre uid.dat.
        String umzug = Weltumzug.ziehe(weltenOrdner(), MARKSTADT,
                eigeneWelt(Weltumzug.ALT) != null || eigeneWelt(MARKSTADT) != null);
        if (umzug != null) {
            getLogger().warning(umzug);
        }
        richteRasterEin();
        var gebaut = new Weltenbau(this, generator, stadtfelder, inseln, wolken,
                getLogger()).baueAlle(liste.welten());
        welten.putAll(gebaut.welten());
        // Die Angaben mit, nicht nur die Welten: Spielmodus und Tor stehen dort, und ein
        // zweites Lesen der config.yml waere eine zweite Wahrheit.
        liste.welten().forEach(angabe -> angaben.put(angabe.name(), angabe));
        // Die Ladeneinheiten NACH den Welten: Sie werden gegen die Kante ihrer Welt
        // geprueft, und die steht in deren Angabe. Ein zweites Lesen des Abschnitts
        // welten: waere eine zweite Wahrheit.
        Map<String, Integer> kanten = new LinkedHashMap<>();
        liste.welten().forEach(angabe -> kanten.put(angabe.name(), angabe.kante()));
        Ladenliste.Ergebnis laeden = Ladenliste.ausKonfiguration(getConfig(), kanten);
        laeden.klagen().forEach(getLogger()::severe);
        laeden.bericht().forEach(getLogger()::info);
        ladenwelt = laeden.welt();
        ladenverzeichnis = laeden.verzeichnis();
        // DER RUNDGANG [Teil D]: hier und nicht an einer eigenen Stelle, weil er die
        // DIESELBEN Kanten braucht wie die Ladeneinheiten - ein Bereich hinter der
        // Weltgrenze ist einer, an den niemand kommt. Und er liegt in derselben Welt:
        // Altfurt. Ein zweites Lesen von welten: waere eine zweite Wahrheit.
        Rundgangsliste.Ergebnis stationen =
                Rundgangsliste.ausKonfiguration(getConfig(), kanten);
        stationen.klagen().forEach(getLogger()::severe);
        stationen.bericht().forEach(getLogger()::info);
        rundgangswelt = stationen.welt();
        rundgangsstationen = stationen.verzeichnis();
        rundgangswege = stationen.wege();
        rundgangsfuehrungswerte = stationen.fuehrung();
        // DIE WEGE VON /weg [06.12.2026]: eigene Datei, nur beim Start gelesen. Eine fehlende
        // Datei ist keine Klage - /weg sagt dann freundlich, dass es keine Wege gibt.
        wegziele = Wegliste.ausDatei(new java.io.File(getDataFolder(), Wegliste.DATEI));
        wegziele.klagen().forEach(getLogger()::severe);
        wegziele.bericht().forEach(getLogger()::info);
        // DIE FUNDSTUECKE [05.12.2026]: hier, aus demselben Grund wie der Rundgang -
        // dieselben Kanten, dieselbe Welt. Dazu die Kosmetik: Jede Kosmetik einer
        // Belohnung wird gegen sie geprueft, und eine fehlende ist eine Klage beim Start
        // statt eines stummen Nichts beim ersten schweren Fund.
        fundliste = Fundliste.ausKonfiguration(getConfig(), kanten,
                wirtschaft.werte().muenzhaus().kosmetik());
        fundliste.klagen().forEach(getLogger()::severe);
        fundliste.bericht().forEach(getLogger()::info);
        // DIE RENNEN [05.12.2026]: hier, aus demselben Grund wie die Fundstuecke -
        // dieselben Kanten, dieselbe Welt, dieselbe Kosmetik als Pruefung der Belohnungen.
        rennliste = Rennliste.ausKonfiguration(getConfig(), kanten,
                wirtschaft.werte().muenzhaus().kosmetik());
        rennliste.klagen().forEach(getLogger()::severe);
        rennliste.bericht().forEach(getLogger()::info);
        // DIE SCHNITZELJAGD [06.12.2026]: hier, aus demselben Grund wie die Fundstuecke -
        // dieselben Kanten, dieselbe Kosmetik. Dazu die Fundstuecke: Keine Station darf auf
        // dem Klickblock eines Fundstuecks liegen.
        jagdliste = Jagdliste.ausKonfiguration(getConfig(), kanten,
                wirtschaft.werte().muenzhaus().kosmetik(), fundliste.verzeichnis());
        jagdliste.klagen().forEach(getLogger()::severe);
        jagdliste.bericht().forEach(getLogger()::info);
        // DIE BUNDESPROJEKTE [07.12.2026]: hier, aus demselben Grund wie die Jagd - dieselbe
        // Kosmetik als Pruefung der Titel, NUR BEIM START.
        bundesprojektliste = Bundesprojektliste.ausKonfiguration(getConfig(),
                wirtschaft.werte().muenzhaus().kosmetik());
        bundesprojektliste.klagen().forEach(getLogger()::severe);
        bundesprojektliste.bericht().forEach(getLogger()::info);
        // DIE PLATZHALTERBAUTEN [Plan 2.1]: hier und nicht an einer eigenen Stelle, aus
        // demselben Grund wie der Rundgang - dieselben Kanten, dieselbe Welt. Dazu
        // bekommt dieser Leser die Quader aller TORE: Ein Bau wird GESETZT, und einer
        // ueber einem Tor mauerte den Durchgang zu. Die Tore kommen aus dem Torbuch,
        // also aus der Datei, die auch die Torwache fragt; ein zweites Lesen waere
        // eine zweite Wahrheit. Und sie kommen NACH der Pruefung oben: Ein
        // verworfenes Tor darf keinen Bau verhindern.
        List<Quader> torquader = torbuch.quader();
        Bautenliste.Ergebnis bauten =
                Bautenliste.ausKonfiguration(getConfig(), kanten, torquader);
        bauten.klagen().forEach(getLogger()::severe);
        bauten.bericht().forEach(getLogger()::info);
        bautenwelt = bauten.welt();
        platzhalterbauten = bauten.verzeichnis();
        List<String> stoffklagen = new ArrayList<>();
        altfurtaufbau = new Altfurtaufbau(
                Baustoffe.ausKonfiguration(getConfig(), stoffklagen));
        // DIE GERECHNETE STADT IST GESTRICHEN [Nutzerentscheid 12.12.2026]: Altfurt ist
        // gebaut und kommt als Welt. Stadtplan, Pflaster, Platzgruen und Torhaeuser
        // rechnet niemand mehr; was davon noch wirken will, beklagt Bautenliste oben.
        stoffklagen.forEach(getLogger()::severe);
        markstadt = gebaut.welten().get(MARKSTADT);
        if (markstadt != null) {
            schreibeRasterstempel(markstadt, gebaut.neu().contains(MARKSTADT));
        }
        // Dieselbe Angabe, aus der die Welt entstand, entscheidet auch ueber ihre Grenze.
        // Vorher las richteWeltgrenzeEin die Einstellung ein zweites Mal und ungefiltert
        // aus der config.yml - mit einem anderen Rueckfall als Weltenliste. Bei einer
        // vertippten Kante standen dann zwei severe-Zeilen desselben Starts untereinander,
        // die sich widersprachen: "entsteht ohne Grenze" und "Weltgrenze 2989".
        Weltangabe stadtangabe = liste.welten().stream()
                .filter(angabe -> angabe.name().equals(MARKSTADT))
                .findFirst()
                .orElse(null);
        if (markstadt == null || stadtangabe == null) {
            getLogger().severe("Ohne Markstadt gibt es nichts zu verwalten - Freimarken"
                    + " bleibt aus. Erwartet wird ein Eintrag welten." + MARKSTADT
                    + " mit art: raster.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (gebaut.neu().contains(MARKSTADT)) {
            // Nur bei einer frisch angelegten Welt: Sonst ueberschriebe jeder Start, was
            // der Betreiber mit /setworldspawn eingestellt hat.
            markstadt.setSpawnLocation(plan.mitteX(0), Stadtboden.BODEN + 1, plan.mitteZ(0));
            getLogger().info("Erscheinungspunkt der Markstadt gesetzt: " + plan.mitteX(0)
                    + "/" + (Stadtboden.BODEN + 1) + "/" + plan.mitteZ(0)
                    + " - die Mitte von Parzelle 0/0.");
        }
        // Erst die Grenze, dann das Besitzbuch: Die Grenze entscheidet, welche
        // Parzellennummern es ueberhaupt gibt, und sie muss stehen, bevor der erste Befehl
        // angemeldet wird - die Brigadier-Grenzen von /freimarken parzelle kommen aus ihr.
        // Der Aufruf steht hier und nicht in ladeMarkstadt(), weil jene Methode vorzeitig
        // zurueckkehrt, wenn die Welt schon geladen ist; dann stuende die Grenze auf dem
        // Vorgabewert einer frischen Welt und waere faktisch keine.
        grenze = richteWeltgrenzeEin(markstadt, stadtangabe);
        buch = new Besitzbuch(grenze, lager, kasse, wirtschaft, zug);
        // [R61a] Parzelle 0/0 traegt das Ankunftshaus - reserviert, solange es an ist. Wem
        // sie schon gehoert, der behaelt sie.
        ankunftsliste = Ankunftsliste.ausKonfiguration(getConfig());
        ankunftsliste.klagen().forEach(getLogger()::severe);
        if (ankunftsliste.gilt(Ankunftshaus.MARKSTADT)) {
            buch.gibReservierung((px, pz) -> px == 0 && pz == 0);
        }

        // Der Schluesseltext, nicht der NamespacedKey: World.key() gibt ein Key zurueck,
            // und ein Vergleich zwischen beiden ist immer falsch, ohne dass es auffaellt.
        String welt = markstadt.key().asString();
        // Die WELT und nicht nur ihr Schluessel: Seit das Zusammenlegen den Weg fuellt,
        // setzen die Befehle Bloecke. Den Schluesseltext holt sich ParzellenBefehle aus
        // derselben Welt - zwei Angaben koennten auseinanderlaufen.
        // Die Sprache geht an ALLE elf Sender auf einmal, und zwar bevor der erste Satz
        // umzieht. Der Grund ist gemessen: Alle elf werden hier gebaut, sieben davon in
        // richteReisenEin in benachbarten Zeilen. Kaeme sie je Bauschritt herein, muesste
        // jeder Umzugsschritt diese Datei und teils dieselbe Methode anfassen -
        // benachbarte Zeilen, zwei Haende, ein verlorener Schreibzug. So fasst nach diesem
        // Schritt kein Umzug FreimarkenPlugin mehr an.
        // DIE WECHSELSTUBE [Teil F]: dieselbe Markkasse, die /mark zeigt, und die
        // Goldkasse aus richteAblageEin. Hier gebaut und nicht in einer eigenen
        // richte-Methode, weil sie nichts einrichtet - kein Zeitgeber, kein Zuhoerer,
        // keine Tabelle. Sie ist eine Regel mit zwei Kassen.
        //
        // Die Goldkasse steht an dieser Stelle schon: richteAblageEin lief weiter oben,
        // in BEIDEN Betriebsarten. Waere sie null, waere es kein stiller Fehler, sondern
        // ein Wurf im Konstruktor von Wechselbuch - beim Start und nicht beim ersten
        // Tausch.
        Wechselbuch wechselbuch = new Wechselbuch(buch.kasse(), goldkasse, wirtschaft,
                uhr, zug);
        // DAS MUENZHAUS [Teil G]: dieselbe Goldkasse wie die Wechselstube - zwei waeren
        // zwei Konten in derselben Waehrung - und derselbe geteilte Wirtschaftsstand,
        // damit /freimarken neuladen den Katalog erreicht.
        //
        // Die MESSUNG als Lambda auf das Feld und nicht als Abhaengigkeit: Der
        // Aufstiegslauf entsteht erst in richteRaengeEin, und er ist die EINE Stelle, die
        // eine Bedingung messen darf. Gemessen wird beim Aufruf, also lange nach dem
        // Bauen. Ist das Feld null - der Start ist vorher abgebrochen -, gilt KEIN
        // Messwert; dann ist jeder Posten mit Bedingung gesperrt, und das ist die sichere
        // Richtung: Lieber kauft niemand, als dass jemand ohne Anspruch kauft.
        Muenzhaus muenzhaus = new Muenzhaus(goldkasse, wirtschaft,
                (wer, gebraucht) -> aufstiegslauf == null
                        ? java.util.Map.of()
                        : aufstiegslauf.messeFuer(wer, gebraucht), zug);
        muenzhaus.gibSteuersperre(steuerweiche);
        // DIE KOSMETIK [Plan 15 Zeile 18a]: gebaut aus DIESEM Muenzhaus - seine Goldkasse,
        // seine Messung, seine Werte. Eine zweite Goldkasse oder Messung kann es so nicht
        // geben (Tafel 31cv). Die Ablage steht seit richteAblageEin, in beiden
        // Betriebsarten.
        //
        // DIE MELDUNG nach jedem Kauf, Anlegen und Ablegen: Spielerschmuck geht an die
        // Anzeige am Namen. Das FELD wird beim Aufruf gelesen - der Kosmetikstand
        // entsteht erst in richteSpielzeitEin, und ist er null (der Start brach davor
        // ab), ist gekauft und angelegt trotzdem; es zeigt dann nur niemand etwas.
        // Stadtschmuck meldet sich an die Karte der Freistaedte [K7] - auch hier das FELD
        // beim Aufruf gelesen: Der Kartenlauf entsteht erst in richteKarteEin, und ohne
        // Karte (keine Freistaedtewelt) ist er null.
        //
        // OHNE KARTE KEIN STADTSCHMUCK ZU KAUFEN [R3, K7-Fund 4]: Das Haus fragt bei jedem
        // Kauf LIVE, ob die Karte angemeldet ist - das Feld beim Aufruf gelesen, denn
        // das Kartenprogramm kann nach uns starten oder fehlen; ohne Freistaedtewelt bleibt
        // kartenziel null. [R4] Und ob sie EINGESCHALTET ist: Mit
        // karte.an: false nimmt der Lauf die Ebene von der Karte - die GELTENDEN Werte,
        // also nach /freimarken neuladen die neuen.
        Kosmetikhaus kosmetikhaus = new Kosmetikhaus(muenzhaus, kosmetikablage,
                (traeger, art) -> {
                    if (art.traeger() == Kosmetikart.Traeger.SPIELER
                            && kosmetikstand != null) {
                        kosmetikstand.erneuere(traeger);
                    }
                    if (art.traeger() == Kosmetikart.Traeger.STADT
                            && kartenlauf != null) {
                        kartenlauf.jetzt(false);
                    }
                }, () -> wirtschaft.werte().zeit().zone(), uhr::instant,
                () -> Kartenziel.stadtschmuckSichtbar(
                        wirtschaft.werte().muenzhaus().kosmetik().karte(), kartenziel));
        kosmetikhausFuerAusbau = kosmetikhaus;
        kosmetikhaus.gibSteuersperre(steuerweiche);
        // TITEL MIT TEAMWORT [K44]: nicht waehlbar, nicht kaufbar.
        kosmetikhaus.gibTitelsperre(this::titelGesperrt);
        if (ausbauFuerKosmetik != null) {
            kosmetikhaus.gibStufenregel(ausbauFuerKosmetik::schmuckErlaubt);
        }
        // DIE LOTTERIE [22.11.2026, Schritt 14]. Sie braucht beide Kassen: Das Los wird
        // in Mark bezahlt, ein Goldgewinn landet auf dem Goldkonto - und das muessen
        // zwei Kassen sein, weil pruefeWaehrung der Goldkasse fuer jeden Markgrund
        // wirft.
        //
        // DER WUERFEL LIEGT HIER und nicht im Kern: Losregel bekommt ihren Wurf als
        // Zahl, genau wie Fangregel von der Angelwache. Ein Zufall im Kern waere eine
        // Probe, die manchmal gruen ist.
        //
        // Die UHR als Lambda auf das Feld, nicht die Uhr selbst: Welcher TAG ein
        // Zeitpunkt ist, entscheidet Lotteriebuch.tagVon aus der eingestellten Zone -
        // der Befehl liefert nur den Augenblick.
        lotteriebuch = new Lotteriebuch(kasse, losablage, wirtschaft, zug);
        lotteriebuch.gibSteuersperre(steuerweiche);
        lotterieBefehle = new LotterieBefehle(lotteriebuch, sprache, uhr::instant,
                new java.util.Random(), Vorratshand::fuer);
        // DER ANGELWETTBEWERB [22.11.2026, Schritt 14]. Nur die MARKkasse: Preise und
        // Startgeld sind Mark, und Goldmark hat hier nichts zu suchen - der Topf ist
        // eine Umverteilung unter Spielern.
        wettbewerbsbuch = new Wettbewerbsbuch(kasse, wettbewerbsablage, wirtschaft, zug);
        // DIE WACHE WIRD HIER GEBAUT und nicht in richteSpielzeitEin: Sie ist der
        // Mitfahrer, den jener Takt braucht, und ein null dort ist ERLAUBT. Ein
        // vergessenes Feld liefe nie und rechnete keinen Wettbewerb ab - ohne dass eine
        // Probe oder eine Startmeldung es sagt.
        wettbewerbswache = new Wettbewerbswache(wettbewerbsbuch, uhr, sprache,
                Spielername::von, () -> getServer().getOnlinePlayers(),
                wer -> getServer().getPlayer(wer), getLogger());
        getServer().getPluginManager().registerEvents(wettbewerbswache, this);
        wettbewerbBefehle = new WettbewerbBefehle(wettbewerbsbuch, sprache,
                uhr::instant, Spielername::von);
        Terminbuch terminbuch = new Terminbuch(terminablage, chronikablage, kasse, zug,
                () -> wirtschaft.werte().kalender(), () -> wirtschaft.werte().zeit().zone());
        terminwache = new Terminwache(terminbuch, terminablage, wettbewerbsbuch, sprache, uhr,
                getServer()::getOnlinePlayers, getLogger());
        getServer().getPluginManager().registerEvents(terminwache, this);
        // Die Strafwache entsteht erst in richteSpielzeitEin, darum wird das Feld beim Aufruf
        // gelesen.
        terminBefehle = new TerminBefehle(terminbuch, sprache, uhr, Spielername::von,
                Spielername::kennungAuchAbwesend,
                (wer, name) -> strafwache.absageFuerChat(wer, name),
                getServer()::getOnlinePlayers, getLogger());
        // Wolkenpflege und Shops kommen erst spaeter dazu, beide werden beim Aufruf gefragt.
        chroniklauf = new Chroniklauf(chronikablage, lager, weltschluessel(freistadtwelt),
                terminablage, wettbewerbsablage,
                () -> wolkenpflege == null ? List.of()
                        : wolkenpflege.punkte().rangliste(weltschluessel(wolkenwelt), 1),
                wirtschaft, uhr, getLogger());
        berichtslauf = new Berichtslauf(berichtsablage,
                () -> shopablage.istGefuellt() ? shopablage.alle() : List.of(),
                Shopware::gegenstand, wirtschaft, uhr, getLogger());
        befehle = new ParzellenBefehle(buch, markstadt, wirtschaft, getLogger(),
                sprache,
                // Das FELD wird beim Aufruf gelesen und nicht beim Bauen: Die Befehle
                // entstehen vor dem Spielzeittakt, mit dem der Bonus entsteht. Die
                // Pruefung auf null faengt den Fall, dass der Start davor abgebrochen
                // ist - dann zeigt /mark seine uebrigen Zeilen.
                wer -> tagesbonus == null ? null : tagesbonus.standZeile(wer, sprache),
                wechselbuch, muenzhaus, Vorratshand::fuer, kosmetikhaus,
                // DIE FREISTADT AM STANDORT, fuer den Stadtschmuck. Das FELD wird beim
                // Aufruf gelesen: Das Freistadtbuch entsteht erst in richteFreistaedteEin,
                // lange nach diesen Befehlen, und ohne Freistaedtewelt gar nicht - dann
                // steht niemand in einer Stadt. Der SCHLUESSEL der Welt und nicht ihr Name,
                // wie beim Besuchslauf: Das Lager fuehrt die Welt unter ihrem Schluessel.
                this::stadtAn);
        if (parzellenSperre != null) {
            befehle.sperren(parzellenSperre);
        }
        // DER TAKT DER BODENARBEIT [11.12.2026, F37]: Fuellen, Zurueckbauen, Abschaetzen
        // und Nachziehen laufen durch EINE Schlange; ein Befehl macht die erste Scheibe,
        // der Rest kommt hier je Tick. Ohne diese Zeile blieben grosse Flaechen halb.
        getServer().getScheduler().runTaskTimer(this, befehle::bodenTakt, 1L, 1L);
        // Der Ladenschutz als ZWEITE Frage derselben Wache [Teil C] - nicht als zweite
        // Wache. Jene deckt fuenfzehn Ereignisarten ab, dreizehn davon ueber dasselbe
        // unterbinden(); eine zweite Liste liefe auseinander, und genau davor warnt ihre
        // eigene Doku.
        //
        // Hier und nicht in richteAblageEin oder richteSpielzeitEin: Gebraucht werden das
        // Ladenverzeichnis aus der config.yml (steht seit dem Lesen der Einstellungen)
        // UND die Mietablage (steht seit richteAblageEin, das weiter oben lief). Dies ist
        // die erste Stelle, an der beide da sind.
        //
        // Die HANDELSTUER [08.11.2026]: Handeln darf jeder, immer und ueberall.
        //
        // Das FELD wird beim Aufruf gelesen und nicht beim Bauen - dieselbe Form wie
        // beim Tagesbonus zwanzig Zeilen weiter oben, und hier aus einem zwingenden
        // Grund: Der Shopklick entsteht erst in richteShopsEin, weil sein
        // Shopzugriff DIESE Wache braucht. Ein Zirkel, den nur ein spaet gelesenes
        // Feld aufloest.
        //
        // Der Lambda reicht NUR weiter und prueft nichts selbst: Was ein Handel ist,
        // entscheidet Shopklick.istHandelsschild an einer Stelle. Eine zweite Pruefung
        // hier waere die zweite Wahrheit, vor der Shopzugriff ausdruecklich warnt.
        //
        // DREI Ortsregeln seit dem 18.11.2026, und zwei davon schliessen dasselbe Loch:
        // In der Welt der Stadtfelder griff bis zum 11.11. GAR KEINE Wache, in
        // Hafenwerder bis heute auch nicht - jeder konnte in jedem Feld jeder fremden
        // Stadt und auf jeder fremden Insel bauen. Beide werden SPAET gelesen, weil
        // ihre Buecher erst in richteFreistaedteEin und richteInselnEin entstehen; bis
        // dahin ist keine von ihnen zustaendig.
        //
        // Die Reihenfolge ist ohne Bedeutung, weil alle drei in verschiedenen WELTEN
        // liegen - sie ist trotzdem festgelegt und nicht dem Zufall einer Menge
        // ueberlassen, damit eine vierte Regel an einer entschiedenen Stelle einzufuegen
        // ist.
        // DER EINSICHTSSTAND VOR DEN WACHEN: Drei von ihnen bekommen ihn als Naht
        // mit, und eine Naht auf ein null-Feld waere ein Wurf beim ersten Klick auf
        // eine Kiste.
        einsichtsstand = new Einsichtsstand(() -> wirtschaft.werte().einsehen());
        // DIE KETTE [B3]: Haeuser hinter dem Ladenschutz - Hausverzeichnis.pruefe haelt
        // Haeuser und Laeden auseinander. Spaet gelesen: Das Hausbuch entsteht erst in
        // richteBahnBEin. Weitere Regeln (C4: fremder Besitz) direkt UEBER dem Anker.
        // Die Kette wird IM Aufruf gemerkt, damit Tafel 31aq sie dort findet.
        schutzwache = new Schutzwache(buch, welt, sprache,
                ortsregeln = Schutzwache.Ortsregel.nacheinander(
                        // [R61a] GANZ VORN: Das Ankunftshaus steht mitten in Bau- und
                        // Farmwelten; weiter hinten gaelte dort die Regel der Welt.
                        Schutzwache.Ortsregel.spaet(() -> ankunftsschutz),
                        new Ladenschutz(ladenverzeichnis, mietablage,
                                weltschluessel(ladenwelt), sprache,
                                getLogger()),
                        Schutzwache.Ortsregel.spaet(() -> hausschutz),
                        // BAHN-C: neue Ortsregeln (mit Komma) direkt UEBER dieser Zeile
                        // BAHN-D: neue Ortsregeln (mit Komma) direkt UEBER dieser Zeile
                        // BAHN-E: neue Ortsregeln (mit Komma) direkt UEBER dieser Zeile
                        // [V45] Die Hochwald-Sicherung: nur zustaendig im Hochwald und nur,
                        // wo ein Feld gesichert ist - sonst Freibau.
                        Schutzwache.Ortsregel.spaet(() -> hochwaldwache),
                        Schutzwache.Ortsregel.spaet(() -> stadtwache),
                        Schutzwache.Ortsregel.spaet(() -> inselwache),
                        Schutzwache.Ortsregel.spaet(() -> wolkenwache)),
                (spieler, block) -> shopklick != null
                        && shopklick.istHandel(spieler, block),
                // DIE EINSICHT als dritte benannte Tuer: Sie oeffnet fremde
                // Behaelter, und zwar NUR diese - bauen und benutzen bleiben
                // verwehrt. Dass darin nichts genommen werden kann, haelt die
                // Einsichtswache weiter unten.
                spieler -> einsichtsstand.schaut(spieler.getUniqueId(),
                        uhr.instant()));
        getServer().getPluginManager().registerEvents(schutzwache, this);
        // DIE KARTE DER BAUWELTEN entsteht HIER, einmal: Sie braucht liste, und die
        // gibt es nur in diesem Lauf. Das Shopbuch liest sie spaeter aus dem Feld.
        bauwelten = bauwelten(liste.welten());
        // DIE WELTREGELN [Schritt 16d] - direkt neben der Schutzwache, und das ist
        // Absicht: Sie beantwortet eine ANDERE Frage (ohne Spieler), holt sie aber
        // aus DERSELBEN Quelle. Wer die eine findet, findet die andere.
        //
        // IMMER angemeldet, auch wenn gerade keine Regel greift: Die Werte kommen
        // als Halter herein, und ein Neuladen kann eine Regel einschalten. Eine
        // Wache, die beim Start ausgelassen wird, waere dann nicht da - und der
        // Betreiber haette die Zeile eingetragen. Das ist der Unterschied zur
        // Blockwache, die beim Start einmal entschieden wird.
        getServer().getPluginManager().registerEvents(
                new Weltwache(() -> wirtschaft.werte().weltregeln(),
                        bauwelten, besitzschutz(), getLogger()), this);
        getLogger().info("Ladenschutz aktiv: " + ladenverzeichnis.anzahl()
                + " Einheiten in " + ladenwelt + " - darin baut, bearbeitet und oeffnet"
                + " Kisten nur der Mieter. Ein freier Stand ist fuer JEDEN gesperrt."
                + " Am Schild eines Kistenshops darf jeder handeln, auch hier.");
        // Die Markierung MUSS stehen, bevor die erste Mark aus Arbeit fliesst: Alles, was
        // vorher gesetzt wurde, gilt danach fuer immer als gewachsener Boden (Plan 9.1).
        // Heute zahlt noch nichts - genau darum steht sie hier und nicht erst mit Teil E.
        //
        // EIGENE Weltmenge und nicht die eine Welt der Schutzwache: Bergmann, Holzfaeller,
        // Bauer und Jaeger arbeiten gar nicht in der Markstadt. Die Menge kommt aus den
        // Welten, die Freimarken selbst gebaut hat - eine zweite Liste in der config.yml
        // liefe auseinander, sobald jemand eine Welt hinzufuegt.
        marken = Chunkmarken.ueberBukkit();
        Set<String> markierteWelten = new TreeSet<>();
        welten.values().forEach(eine -> markierteWelten.add(eine.key().asString()));
        // Der Sammler und die Wache VOR der Setzwache: Jene braucht ihn als Zahlmeister.
        // Das Buch ist eine lokale Variable und kein Feld - gehalten wird es von der
        // Wache und sonst von niemandem, und als Feld blieb es beim Abschalten mit allen
        // gesammelten Pfennigen stehen (dieselbe Begruendung wie beim Spielzeitbuch).
        Verdienstbuch verdienstbuch = new Verdienstbuch(kasse, wirtschaft, uhr,
                getLogger());
        // Der Zeitgeber kommt als Naht herein und nicht als this: So ist der Zweig, in
        // dem Geld entsteht, ohne laufenden Server pruefbar. Gestellt wird er im
        // HAUPTFADEN und nicht nebenlaeufig - die Datenschicht haelt EINE Verbindung, und
        // MariaKasse schaltet darauf autoCommit um; ein zweiter Faden committete dort die
        // halbe Buchung des Hauptfadens mit.
        verdienstwache = new Verdienstwache((schlag, abstand) -> {
            BukkitTask aufgabe = getServer().getScheduler()
                    .runTaskTimer(this, schlag, abstand, abstand);
            return aufgabe::cancel;
        }, verdienstbuch, marken, berufsablage, wirtschaft, markierteWelten,
                weltschluessel(inselwelt), sprache,
                getLogger());
        getServer().getPluginManager().registerEvents(verdienstwache, this);
        // Die Berufsstufen [J1]: der Zuschlag je Beruf an der EINEN Rechenstelle.
        berufsstufenbuch = new de.freimarken.kern.Berufsstufenbuch(berufsstufenablage, kasse,
                zug, () -> wirtschaft.werte().berufsstufen(), uhr::instant);
        berufsstufenbuch.gibSteuersperre(steuerweiche);
        verdienstwache.setzeStufen((wer, gehalten) -> de.freimarken.kern.Berufsstufenbuch
                .zuschlaege(wirtschaft.werte().berufsstufen(), berufsstufenbuch.stufen(wer),
                        berufe, gehalten));
        verdienstwache.starte();
        richteSeehandelEin();
        richteFaehigkeitenEin(markierteWelten, verdienstbuch);
        // DIESELBE Weltmenge fuer Markieren und Zahlen: Zwei Listen liefen auseinander,
        // und dann waere eine Welt dabei, in der verdient und nicht markiert wird - das
        // ist die Gelddruckmaschine.
        getServer().getPluginManager().registerEvents(
                setzwache = new Setzwache(marken, markierteWelten,
                        verdienstwache::zahleFuerSetzen,
                        // Bei JEDEM Setzen neu gefragt und nicht einmal gemerkt: So wirkt
                        // eine Aenderung an verdienst.saatgut sofort nach dem Neuladen.
                        art -> wirtschaft.werte().verdienst().istSaatgut(
                                art.name().toLowerCase(Locale.ROOT))),
                this);
        // Weltregeln Berufe [J44]: der Generator formt markiert - bei jedem Formen neu
        // gefragt, damit verdienst.generator nach dem Neuladen sofort wirkt.
        setzwache.gibGeneratorfrage(art -> wirtschaft.werte().verdienst().istGeneratorblock(
                art.name().toLowerCase(Locale.ROOT)));
        getLogger().info("Blockmarken und Verdienst aktiv in " + markierteWelten.size()
                + " Welten - ein gesetzter Block zahlt beim Abbauen nichts. Die Marken"
                + " liegen im Chunk, nicht in der Datenbank.");
        getLogger().info("Lohnliste: "
                + wirtschaft.werte().verdienst().loehne().anzahl() + " Saetze, "
                + (wirtschaft.werte().verdienst().gedeckelt()
                        ? "Tagesdeckel " + wirtschaft.werte().verdienst().tagesdeckel()
                                + " Mark je Spieler."
                        : "OHNE Tagesdeckel.")
                + " Gebucht wird gesammelt, nicht je Block.");
        // Diese Zeile ist am 10.11.2026 zweimal falsch geworden und zweimal berichtigt:
        // Erst stand hier "Verkauft wird nur in der Ankunftswelt" (die Weltpruefung war
        // mit /markt verkaufen gegangen), dann nannte sie die Zahl der Materialien im
        // Sortiment - und das Sortiment ist mit der Tafel gefallen. Geblieben ist der
        // DECKEL; wie viele Staende stehen, sagt die Zeile der Kistenshops weiter unten,
        // und die kann es erst, wenn die Shops gelesen sind.
        getLogger().info("Bundesmarkt: "
                + (wirtschaft.werte().markt().gedeckelt()
                        ? "Tagesdeckel " + wirtschaft.werte().markt().tagesdeckel()
                                + " Mark je Spieler und Tag."
                        : "OHNE Tagesdeckel - wer an einem Bundschild verkauft, kann"
                                + " beliebig viel am Tag bekommen.")
                + " Was der Bund handelt, entscheiden seine Schilder; /markt zeigt sie.");
        richteBlockbuchEin();
        richteTruheEin();
        // Das Verzeichnis der Warpziele zuerst: Das Freistadtbuch fragt es, ob ein
        // Stadtname einer Welt gehoert, und richteReisenEin baut daraus den Warpbefehl.
        // Ein Verzeichnis je Stelle waeren zwei Listen derselben Welten.
        warpverzeichnis = Warpverzeichnis.ausWelten(List.copyOf(welten.keySet()));
        // Dann das Buch, und ERST DANN die Reise: Der Warpbefehl traegt einen Zweig
        // /warp freistadt <name>, und der braucht das Buch.
        richteFreistaedteEin();
        // DIE KARTE DER FREISTAEDTE [K7] gleich danach: Sie braucht das Buch, und ihr Lauf
        // muss stehen, bevor richteSpielzeitEin ihn dem Takt mitgibt (Tafel 31ai).
        richteKarteEin();
        // NACH den Freistaedten, und die Reihenfolge ist hier ohne Zwang: Die beiden
        // Buecher wissen nichts voneinander. Sie steht trotzdem fest, damit das
        // Startprotokoll immer dieselbe Gestalt hat.
        richteInselnEin();
        // NACH den Inseln, und wieder ohne Zwang: Die Buecher wissen nichts voneinander.
        // Die Reihenfolge steht fest, damit das Startprotokoll immer dieselbe Gestalt
        // hat - und sie steht VOR richteReisenEin, weil die Ankunftsplattform stehen
        // muss, bevor der Warpbefehl die Ankunftspunkte aller Welten prueft.
        // VOR den Wolken, und das ist kein Geschmack: Beide setzen Bloecke in eine Welt,
        // und wer das Protokoll liest, soll die zwei Haende beieinander finden.
        richteAltfurtEin();
        richteWolkenEin();
        richteReisenEin(ankunftswelt);
        richteHandelEin();
        // DIE RENNEN VOR dem Spielzeittakt: Ihr Mitfahrer (renntakt) geht in den Takt, und
        // ein Feld, das danach gefuellt wird, kaeme dort nie an (Tafel 31ai).
        richteRennenEin();
        // DER STADTFRIEDEN NACH den Rennen: Er laesst deren Leihgaben durch, und die
        // Welten stehen da. Eine eigene Wache - die Begruendung steht an Stadtfrieden.
        richteStadtfriedenEin();
        // DIE WERKSTATT [07.12.2026]: ganzer Server, keine Welt - darum gleich daneben.
        richteWerkstattEin();
        richteSpielzeitEin();
        // NACH der Spielzeit, und das ist kein Geschmack: Die Bedingungen der Rangleiter
        // werden an ihr gemessen. Steht die Leiter vor ihr im Protokoll, liest der
        // Betreiber eine Huerde, deren Messstelle er noch nicht gesehen hat.
        nenneRaenge();
        // NACH den Raengen, und aus demselben Grund wie jene nach der Spielzeit stehen:
        // Rollen und Raenge sind beides Rechtequellen, und wer die eine Zeile liest, will
        // die andere daneben haben. Was eine Rolle gibt, wirkt nur zusammen mit dem, was
        // die Leiter schon gibt.
        nenneTeam();
        getLogger().info(Meldeliste.rechenprobe(wirtschaft.werte().melden()));
        // Die Strafen DANEBEN, und aus demselben Grund, aus dem die Rollen neben den
        // Raengen stehen: Melden und Strafen sind ein Vorgang. Wer liest, dass drei
        // Meldungen je Spieler offen sein duerfen, will daneben lesen, wie lange ein
        // Moderator dafuer sperren darf.
        getLogger().info(Strafliste.rechenprobe(wirtschaft.werte().strafen()));
        getLogger().info(Einsichtsliste.rechenprobe(wirtschaft.werte().einsehen()));
        nenneGoldmark();
        // Beim Start liest niemand ausser dem Protokoll mit.
        nennePostenOhneWort(Audience.empty());
        nenneVerwaisteKosmetik(Audience.empty());
        nenneUnlieferbarePosten();
        berichtRunde49().forEach(getLogger()::info); // Runde 49 [N49]
        vorgabeluecken().ifPresent(getLogger()::info);
        registriereBefehle();

        getLogger().info("Freimarken " + getPluginMeta().getVersion()
                + " bereit - Java " + Runtime.version().feature()
                + ", Ablage " + (fluechtig ? "FLUECHTIG" : "MariaDB"));

        nenneNichtVorgenerierte();
        richteAnkunftEin();
        nenneSchlechteAnkunft();
        // ZULETZT die Anzeige am Namen fuer alle, die schon da sind - nach einem
        // Plugin-Neustart bei laufendem Server sind das alle Anwesenden, und ohne diese
        // Zeile truegen sie ihren Schmuck erst nach dem naechsten Beitritt.
        ladeMitgliederDerAnwesenden();
        zeigeKosmetikAllen();
    }

    /**
     * Setzt die Anzeige am Namen fuer jeden Anwesenden neu - am Ende des Starts und nach
     * jedem Neuladen [Plan 15 Zeile 18a, K5].
     *
     * <p>Nach dem Neuladen setzt das auch zurueck, was abgeschaltet wurde: Ein Ort mit
     * {@code false} unter {@code muenzhaus.kosmetik.anzeige} wird geleert, ein Posten, den
     * die Datei nicht mehr kennt, verschwindet vom Namen.
     */
    private void zeigeKosmetikAllen() {
        if (kosmetikstand == null) {
            return;
        }
        int geschmueckt = kosmetikstand.alleErneuern();
        getLogger().info("Kosmetik am Namen neu gesetzt: " + geschmueckt + " von "
                + getServer().getOnlinePlayers().size() + " Anwesenden tragen etwas.");
    }

    /**
     * Nennt jeden angelegten Posten, der nicht mehr zu sehen ist - beim Start und nach
     * jedem Neuladen [Plan 15 Zeile 18a, K5].
     *
     * <p>Ein Posten, der aus der Datei verschwindet oder dort unter einer anderen Art
     * steht, wird niemandem genommen; er ist nur unsichtbar. Ohne diese Zeile erfuehre
     * der Betreiber davon erst von einem Spieler, der seinen Titel vermisst. Welche Posten
     * genannt werden, rechnet {@link Kosmetikstand#verwaisteZeilen} - mit derselben Frage,
     * die die Anzeige stellt.
     *
     * @param empfaenger wer neu geladen hat und die Zeilen auch lesen soll; beim Start
     *                   {@link Audience#empty()}
     */
    private void nenneVerwaisteKosmetik(Audience empfaenger) {
        List<String> zeilen;
        try {
            zeilen = Kosmetikstand.verwaisteZeilen(kosmetikablage.angelegtJePosten(),
                    wirtschaft.werte().muenzhaus().kosmetik());
        } catch (RuntimeException fehler) {
            zeilen = List.of("Kosmetik: welche Posten angelegt sind, liess sich nicht"
                    + " lesen - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Ob einer verwaist ist, sagt erst der"
                    + " naechste Start oder das naechste Neuladen.");
        }
        for (String zeile : zeilen) {
            getLogger().warning(zeile);
            empfaenger.sendMessage(Component.text(zeile, NamedTextColor.RED));
        }
    }

    /**
     * Richtet das Blockbuch ein - Leser, Sammler, Wache, Zeitgeber.
     *
     * <p><b>Die Welten kommen als NAME herein und werden hier zum SCHLUESSEL.</b> Das ist
     * genau die Umwandlung, deren Fehlen am 09.11.2026 den ganzen Ladenbereich tot legte:
     * Die {@code config.yml} schreibt {@code altfurt}, die Welt traegt
     * {@code freimarken:altfurt}. Uebergeben wird darum {@link #weltschluessel} als Naht
     * und nicht der rohe Name - so bleibt die Umwandlung an EINER Stelle, und der Leser
     * ist trotzdem ohne laufenden Server pruefbar.
     *
     * <p><b>Der Zeitgeber kommt als Naht herein und nicht als {@code this}</b>, wie bei
     * {@link Verdienstwache}: Gestellt wird er im HAUPTFADEN und nicht nebenlaeufig - die
     * Datenschicht haelt EINE Verbindung, und MariaKasse schaltet darauf
     * {@code autoCommit} um; ein zweiter Faden committete dort die halbe Buchung des
     * Hauptfadens mit.
     *
     * <p>Schreibt das Buch in keiner Welt etwas, wird die Wache GAR NICHT angemeldet: Ein
     * Hoerer an jedem Blockereignis, der nur vergleicht und verwirft, ist Arbeit fuer
     * nichts - und ein Zeitgeber, der jede Sekunde einen leeren Stapel abgibt, auch. Der
     * Leser hat diesen Zustand schon laut gesagt.
     */
    private void richteBlockbuchEin() {
        var gelesen = Blockbuchliste.ausKonfiguration(getConfig(), welten.keySet(),
                this::weltschluessel);
        gelesen.klagen().forEach(getLogger()::severe);
        gelesen.bericht().forEach(getLogger()::info);
        // DIE RAEUMUNG ZUERST, und zwar AUCH wenn nichts geschrieben wird. Wer das Buch
        // abschaltet, will seine alten Zeilen nicht fuer immer behalten - und sie waeren
        // sonst unloeschbar, weil niemand mehr aufraeumt. Sie haengt am Spielzeittakt und
        // nicht an der Wache darunter, genau aus diesem Grund.
        blockbuchwerte = gelesen.werte();
        blockbuchstart = Blockbuchstand.abbild(getConfig()); // [R50 G50]
        rueckweggrenzen = gelesen.grenzen();
        blockraeumung = new Blockraeumung(blockbuchablage, behaelterbuch, gelesen.werte(),
                wirtschaft,
                uhr, getLogger());
        if (!gelesen.werte().schreibtIrgendwo()) {
            return;
        }
        // Das Buch ist eine lokale Variable und kein Feld - gehalten wird es von der
        // Wache und sonst von niemandem. Als Feld blieb es beim Abschalten mit allen
        // gesammelten Zeilen stehen (dieselbe Begruendung wie beim Verdienstbuch).
        Blockbuch buch = new Blockbuch(blockbuchablage, behaelterbuch, getLogger());
        // Saugende Trichter [A43n]: Sammelfenster aus blockbuch.trichter-sammeln-sekunden.
        buch.trichterSekunden(gelesen.trichterSekunden());
        blockwache = new Blockwache((schlag, abstand) -> {
            BukkitTask aufgabe = getServer().getScheduler()
                    .runTaskTimer(this, schlag, abstand, abstand);
            return aufgabe::cancel;
        }, buch, gelesen.werte(), uhr, getLogger());
        getServer().getPluginManager().registerEvents(blockwache, this);
        // Das Truhenbuch [G42]: dieselbe Sammlung und derselbe Takt wie die Bloecke.
        getServer().getPluginManager().registerEvents(new Behaelterwache(buch, uhr), this);
        blockwache.starte();
        getLogger().info("Blockbuch aktiv - geschrieben wird gesammelt, nicht je Block."
                + " Abgewiesene Versuche kommen mit, wo sie eingetragen sind: Ein Dutzend"
                + " davon an einer fremden Parzelle ist der Fund, bei dem nichts"
                + " passiert ist.");
    }

    /**
     * Die Wirtschaftswerte samt WELTREGELN - fuer den Start und fuer das
     * Neuladen.
     *
     * <p>EINE Methode fuer beide Wege, und das ist kein Geschmack: Es gibt zwei
     * Aufrufstellen, und haette jede ihren eigenen Rumpf, waere eine von ihnen
     * irgendwann anders. Ist das die des Neuladens, aendert ein Betreiber den
     * Schutz einer Welt und nichts geschieht - der schlimmste der stillen
     * Faelle, weil er den Betreiber in Sicherheit wiegt.
     *
     * <p>Die Weltregeln liest ein EIGENER Leser: Er braucht die Weltnamen und den
     * Schluesselmacher, und die Wirtschaftsliste kennt beide nicht. Die Namen
     * kommen aus der DATEI und nicht aus den gebauten Welten, denn diese
     * Methode laeuft, bevor die Welten stehen - und die Klage sagt ohnehin
     * "steht nicht in welten:", also ueber die Datei.
     */
    private Wirtschaftsliste.Ergebnis lieseWirtschaft() {
        var gelesen = Wirtschaftsliste.ausKonfiguration(getConfig(), berufe);
        var abschnitt = getConfig().getConfigurationSection("welten");
        var namen = abschnitt == null ? java.util.Set.<String>of()
                : abschnitt.getKeys(false);
        // DIE BAUWELTEN, und sie kommen hier unmittelbar aus der Datei: Diese
        // Methode laeuft, BEVOR die Welten entstehen - liste.welten() gibt es noch
        // nicht. Gelesen wird mit demselben Parser (Weltenliste.art) und derselben
        // Entscheidung (Weltangabe.Art.hatBauland), damit nicht zwei Stellen zwei
        // Listen von Bauwelten kennen.
        var bauwelten = new LinkedHashSet<String>();
        for (String name : namen) {
            var eintrag = abschnitt.getConfigurationSection(name);
            var art = Weltenliste.art(eintrag == null ? null
                    : eintrag.getString("art"));
            if (art != null && art.hatBauland()) {
                bauwelten.add(weltschluessel(name));
            }
        }
        var regeln = Weltregelliste.ausKonfiguration(getConfig(), namen,
                this::weltschluessel,
                // [R50 G50] der Hochwald traegt gesicherte Felder: Grenzregeln wirken dort
                Weltregelliste.mitHochwald(bauwelten, getConfig(), this::weltschluessel));
        var klagen = new java.util.ArrayList<>(gelesen.klagen());
        klagen.addAll(regeln.klagen());
        var bericht = new java.util.ArrayList<>(gelesen.bericht());
        bericht.addAll(regeln.bericht());
        return new Wirtschaftsliste.Ergebnis(
                gelesen.werte().mitWeltregeln(regeln.werte()),
                java.util.List.copyOf(klagen), java.util.List.copyOf(bericht));
    }

    /**
     * Liest die {@code sprache.yml} - mit der einen Wache, die keine Probe ersetzen kann.
     *
     * <p>{@link Sprachliste} spricht {@code org.yaml.snakeyaml} unmittelbar an. Beim
     * Uebersetzen ist das belegt - das POM von {@code paper-api} fuehrt
     * {@code snakeyaml:2.2} mit {@code scope compile}, die Jar liegt im Cache, und die
     * Proben laufen durch dieselbe Methode. Was keine Probe im Gradle-Lauf zeigen kann,
     * ist Papers Klassenlader im laufenden Server. Faellt er aus, gelten die
     * ausgelieferten Saetze, der Server laeuft, und die Klage sagt den Grund - dieselbe
     * Linie wie bei jeder anderen Klage.
     *
     * <p>{@link Sprachliste#nichtsGelesen} gibt dafuer ein Ergebnis mit
     * {@code buch() == null} und genau dieser einen Klage. Damit geht es durch denselben
     * Weg wie jeder andere Mangel, und {@code uebernimm} wird nie mit {@code null}
     * gerufen.
     */
    private Sprachliste.Ergebnis lieseSprache() {
        String lesefehler = Sprachliste.lesefehler(getDataFolder());
        if (lesefehler != null) {
            return new Sprachliste.Ergebnis(ausgelieferteSaetze, List.of(),
                    List.of(lesefehler));
        }
        try {
            return Sprachliste.ausDatei(getDataFolder(), ausgelieferteSaetze);
        } catch (LinkageError nichtDa) {
            return Sprachliste.nichtsGelesen(Sprachliste.DATEI + " kann nicht geprueft"
                    + " werden (" + nichtDa + ") - es gelten die ausgelieferten Saetze."
                    + " Keine Zeile aus deiner Datei wird uebernommen, solange das so"
                    + " ist.");
        }
    }

    @Override
    public void onDisable() {
        // DIE GEGNER ZUERST [Q45]: Bosse und Gefolge weg; die Kampfzeilen bleiben OFFEN, der
        // naechste Start erstattet die Lockmittel. [R50 B50] Ausnahme: ein Wither mit Erbauer
        // wird schon hier ERSTATTET geschlossen (Erstattung ins Fach, Gegnerwache.beende).
        // Eigener Block - ein Wurf haelt nichts auf.
        if (gegnerwache != null) {
            try {
                gegnerwache.beende();
            } catch (RuntimeException | LinkageError fehler) {
                getLogger().log(Level.SEVERE, "Die Gegner liessen sich beim Abschalten nicht"
                        + " beenden: " + fehler.getClass().getSimpleName(), fehler);
            }
        }
        // DIE BAHNEN ZUERST [08.12.2026, R0]: Ihre Laeufe enden, solange die Datenbank
        // steht. Jede fuer sich - ein Wurf in einer haelt die anderen nicht auf.
        for (Runnable beende : List.<Runnable>of(this::beendeBahnA, this::beendeBahnB,
                this::beendeBahnC,
                this::beendeBahnD,
                this::beendeBahnE,
                this::beendeRunde49, // Runde 49 [N49]
                this::beendeAuktion)) { // BAHN-H44 [H44b]
            try {
                beende.run();
            } catch (RuntimeException | LinkageError fehler) {
                getLogger().log(Level.SEVERE, "Eine Bahn liess sich beim Abschalten nicht"
                        + " beenden: " + fehler.getClass().getSimpleName(), fehler);
            }
        }
        // VOR allem Abbau die Faehigkeiten [Gutachten J4a]: Ein fluechtiger Glueck-
        // Modifikator bliebe nach einem Neuladen am Spieler, eine offene Feldwerkbank offen
        // und ein Lockruf-Lauf ohne Ende.
        if (faehigkeiten != null) {
            for (Player p : getServer().getOnlinePlayers()) {
                try {
                    faehigkeiten.beendeAlle(p, Faehigkeiten.Endgrund.ABMELDEN);
                } catch (RuntimeException | LinkageError fehler) {
                    getLogger().log(Level.SEVERE, "Die Faehigkeiten von " + p.getName()
                            + " liessen sich beim Abschalten nicht beenden", fehler);
                }
            }
        }
        // Die Shopbesitzer-Meldung [K44 Nacharbeit]: was noch im Speicher liegt, in die
        // Ablage, solange die Datenbank steht.
        if (shopmeldung != null) {
            shopmeldung.beimHerunterfahren();
        }
        // DANN die Bankfachfenster [J5], vor allem anderen Abbau: zurueckschreiben, solange
        // die Datenbank steht, und schliessen, bevor niemand mehr auf Klicks hoert.
        if (bankfachfenster != null) {
            try {
                bankfachfenster.schliesseAlle();
            } catch (RuntimeException | LinkageError fehler) {
                getLogger().log(Level.SEVERE, "Die Bankfachfenster liessen sich beim"
                        + " Abschalten nicht schliessen", fehler);
            }
            bankfachfenster = null;
        }
        // ZUERST die Handelsfenster: Danach hoert niemand mehr auf Klicks, und die Kopien darin
        // waeren Gegenstaende zum Mitnehmen.
        if (handelsfenster != null) {
            try {
                handelsfenster.brichAllesAb(getServer().getOnlinePlayers());
            } catch (RuntimeException | LinkageError fehler) {
                getLogger().log(Level.SEVERE, "Die Handelsfenster liessen sich beim Abschalten"
                        + " nicht schliessen", fehler);
            }
            handelsfenster = null;
        }
        // Die Bodenarbeit zu Ende [F37], solange die Welt noch steht: Ein halber
        // Zurueckbau liesse Gras auf einer Strasse, deren Gruppe die Ablage nicht mehr kennt.
        if (befehle != null) {
            abschalten("Bodenlauf", () -> { befehle.bodenLeerlaufen(); });
        }
        // Geplante Spruenge zuerst: Eine Aufgabe, die nach dem Abschalten feuert, haette
        // keine Reise mehr, durch die sie laufen koennte.
        if (aufwaermzeit != null) {
            abschalten("Aufwaermzeit", () -> { aufwaermzeit.brichAllesAb(); });
        }
        // Dann der Spielzeittakt, und zwar VOR datenbank.close(): Erst wird der Zeitgeber
        // abgemeldet, damit nicht mitten im Abrechnen noch ein Takt dazukommt, dann wird
        // jede offene Sitzung weggeschrieben - solange die Verbindung noch steht.
        // Andersherum waere die letzte Sitzung jedes anwesenden Spielers verloren, und eine
        // Ablage, die nach close() noch schreibt, baut eine neue Verbindung auf, die
        // niemand mehr schliesst.
        // Die Rennboote, VOR dem Spielzeittakt: Ein Boot, das stehen bliebe, laege am
        // Anleger, und wer darin sass, fuehre ohne Uhr weiter.
        if (rennaushang != null) {
            abschalten("Rennaushang", () -> { rennaushang.beende(); });
            rennaushang = null;
        }
        if (spendenaushang != null) {
            abschalten("Spendenaushang", () -> { spendenaushang.beende(); });
            spendenaushang = null;
        }
        if (werbeaushang != null) {
            abschalten("Werbeaushang", () -> { werbeaushang.beende(); });
            werbeaushang = null;
        }
        if (spendenhalle != null) {
            abschalten("Spendenhalle", () -> { spendenhalle.beende(); });
            spendenhalle = null;
        }
        if (schmiedaushang != null) {
            abschalten("Schmiedaushang", () -> { schmiedaushang.beende(); });
            schmiedaushang = null;
        }
        if (meisteraushang != null) {
            abschalten("Meisteraushang", () -> { meisteraushang.beende(); });
            meisteraushang = null;
        }
        if (ortsfiguren != null) {
            abschalten("Ortsfiguren", () -> { ortsfiguren.beende(); });
            ortsfiguren = null;
        }
        if (jagdaushang != null) {
            abschalten("Jagdaushang", () -> { jagdaushang.beende(); });
            jagdaushang = null;
        }
        if (rennleitung != null) {
            abschalten("Rennleitung", () -> { rennleitung.beende(); });
            rennleitung = null;
        }
        if (leihgaben != null) {
            // Nach der Rennleitung: Jede Leihgabe geht beim Ende des Plugins zurueck.
            abschalten("Leihgaben", () -> {
                leihgaben.raeumeAlle(getServer().getOnlinePlayers(), getServer().getWorlds());
            });
            leihgaben = null;
        }
        // Die Anzeigen des Rundgangs [05.12.2026]: Sonst bliebe sie bei jedem Anwesenden
        // stehen, bis er neu verbindet - mit einem Ziel, zu dem keine Spur mehr fuehrt.
        if (wegfuehrung != null) {
            abschalten("Wegfuehrung", () -> { wegfuehrung.allesAus(); });
            wegfuehrung = null;
        }
        if (rundgangsfuehrung != null) {
            abschalten("Rundgangsfuehrung", () -> { rundgangsfuehrung.allesAus(); });
            rundgangsfuehrung = null;
        }
        if (spielzeitwache != null) {
            abschalten("Spielzeittakt", () -> { spielzeitwache.beende(); });
            spielzeitwache = null;
        }
        // Derselbe Grund, dieselbe Reihenfolge: erst abmelden, dann das Gesammelte
        // buchen, und beides VOR datenbank.close() - sonst ist der letzte Verdienst jedes
        // anwesenden Spielers verloren.
        if (verdienstwache != null) {
            abschalten("Verdienst", () -> { verdienstwache.beende(); });
            verdienstwache = null;
        }
        // Und das Blockbuch, aus genau demselben Grund und immer noch VOR
        // datenbank.close(): Der Stapel haelt bis zu eine Sekunde Spielgeschehen. Gerade
        // die letzte Sekunde ist die, nach der jemand fragt, wenn ein Server unerwartet
        // herunterfaehrt - und ein Buch, dem genau dort eine Zeile fehlt, beantwortet die
        // eine Frage nicht, fuer die es gebaut ist.
        if (blockwache != null) {
            abschalten("Blockbuch", () -> { blockwache.beende(); });
            blockwache = null;
        }
        // Die geplanten Beitrittsfeuerwerke [Plan 15 Zeile 18a, K6]: abbrechen, bevor der
        // Kosmetikstand leer ist - eine Zuendung danach fragte einen Stand, den es nicht
        // mehr gibt. Im Fang, aus demselben Grund wie darunter.
        if (feuerwerkwache != null) {
            try {
                getLogger().info("Beitrittsfeuerwerk: " + feuerwerkwache.beende()
                        + " geplante Zuendung(en) abgebrochen.");
            } catch (RuntimeException | LinkageError fehler) {
                getLogger().severe("Die geplanten Beitrittsfeuerwerke liessen sich beim"
                        + " Abschalten nicht abbrechen - " + fehler.getClass().getSimpleName()
                        + ": " + fehler.getMessage() + ". Bukkit bricht die Aufgaben des"
                        + " Plugins ohnehin ab.");
            }
            feuerwerkwache = null;
        }
        // Die Anzeige am Namen, ebenfalls VOR datenbank.close() [Plan 15 Zeile 18a]: Jeder
        // Anwesende wird zurueckgesetzt, und jedes unserer Teams verlaesst das
        // Haupt-Scoreboard. PFLICHT, denn jenes steht in der scoreboard.dat - ohne diese
        // Zeilen truege ein Spieler nach dem Entfernen des Plugins seinen Titel fuer immer.
        //
        // IM FANG [R2, K5-G4]: Wirft ein Bukkit-Aufruf darin - auch ein LinkageError nach
        // einem Jar-Tausch -, muessen das Schliessen der Datenbank und das Abnehmen des
        // Befehlsfilters darunter trotzdem laufen. Die Teams fegt dann der naechste Start.
        if (kosmetikstand != null) {
            try {
                int geraeumt = kosmetikstand.beende();
                getLogger().info("Kosmetik am Namen abgebaut: " + geraeumt + " Team(s)"
                        + " weggeraeumt.");
            } catch (RuntimeException | LinkageError fehler) {
                getLogger().severe("Kosmetik am Namen liess sich beim Abschalten nicht"
                        + " abbauen - " + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ". Teams mit fmk_ und einem Spielernamen"
                        + " koennen in der scoreboard.dat stehen; der naechste Start fegt"
                        + " sie weg.");
            }
            kosmetikstand = null;
        }
        // Die Karte der Freistaedte [K7]: nach dem Abschalten schreibt keiner mehr in
        // die Kartendatei. Im Fang: Das Schliessen der Datenbank darunter muss laufen.
        kartenlauf = null;
        if (kartenziel != null) {
            try {
                kartenziel.beende();
            } catch (RuntimeException | LinkageError fehler) {
                getLogger().severe("Die Karte der Freistaedte liess sich beim Abschalten"
                        + " nicht beenden - " + fehler.getClass().getSimpleName()
                        + ": " + fehler.getMessage() + ".");
            }
            kartenziel = null;
        }
        if (handelsklaerung != null) {
            try {
                handelsklaerung.beende();
            } catch (RuntimeException | LinkageError fehler) {
                getLogger().log(Level.SEVERE, "Ob ein Handel offen blieb, liess sich beim"
                        + " Abschalten nicht klaeren", fehler);
            }
            handelsklaerung = null;
        }
        if (datenbank != null) {
            abschalten("Datenbank", () -> { datenbank.close(); });
            datenbank = null;
        }
        // ZULETZT der Befehlsfilter: Bis hierher kann noch jemand protokollieren. Danach
        // haengt kein Filter aus diesem Klassenlader mehr an der Wurzel.
        if (befehlsfilter != null) {
            befehlsfilter.nimmAb();
            befehlsfilter = null;
        }
    }

    /**
     * Ein Schritt des Abschaltens im eigenen Fang [08.12.2026, Gutachten last]: Wirft er,
     * laufen die Schritte danach trotzdem - Verdienst, Leihgaben, Blockbuch, Datenbank.
     */
    private void abschalten(String was, Runnable schritt) {
        try {
            schritt.run();
        } catch (RuntimeException | LinkageError fehler) {
            getLogger().log(Level.SEVERE, was + " liess sich beim Abschalten nicht beenden ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
        }
    }

    /**
     * Richtet die Freie Truhe ein - Stellen lesen, Lauf bauen, Wache anmelden.
     *
     * <p><b>Nach {@link #richteBlockbuchEin} und VOR {@link #richteSpielzeitEin}</b>: Der
     * Lauf ist ein Mitfahrer im Spielzeittakt und muss stehen, bevor jener angelegt wird.
     *
     * <p><b>Die Stellen kommen aus dem Abschnitt {@code freie-truhe:}, die Welt aus
     * {@code laeden.welt}.</b> Der Weltschluessel entsteht ueber {@link #weltschluessel}
     * und nirgends sonst - genau diese Handarbeit hat am 09.11.2026 den ganzen
     * Ladenbereich tot gelegt. Das Ladenverzeichnis geht mit herein, damit eine Stelle
     * INNERHALB einer Ladeneinheit beklagt wird: Dort kaeme niemand ausser dem Mieter
     * heran, und der nimmt ohne Deckel.
     *
     * <p><b>Der LAUF entsteht immer, die WACHE nur mit Stellen.</b> Ein Hoerer an jedem
     * Inventarereignis, der nur vergleicht und verwirft, ist Arbeit fuer nichts; alte
     * Tageszeilen muessen trotzdem weggehen.
     */
    private void richteTruheEin() {
        var stellen = Truhenliste.stellen(getConfig(), weltschluessel(ladenwelt),
                ladenverzeichnis);
        truhenstellen = stellen.verzeichnis();
        stellen.klagen().forEach(getLogger()::severe);
        stellen.bericht().forEach(getLogger()::info);
        Truhenbuch buch = new Truhenbuch(stellen.verzeichnis(), truhenablage, wirtschaft,
                uhr, getLogger());
        truhenlauf = new Truhenlauf(buch,
                new Truhenleerung(getServer(), getLogger()), getLogger());
        if (!buch.gibtTruhen()) {
            return;
        }
        getServer().getPluginManager().registerEvents(new Truhenwache(buch, sprache),
                this);
        getLogger().info(Truhenliste.rechenprobe(wirtschaft.werte().truhe()));
    }

    /**
     * DIE RENNEN [05.12.2026]: das Buch, die geplanten Bootsrennen, die Leitung (Zuhoerer und
     * eigener Zeitgeber fuer Handbalken und Countdown), der Mitfahrer im Spielzeittakt und der
     * Befehl.
     *
     * <p>Buch, Takt und Befehl stehen IMMER - {@code /rennen} antwortet auch ohne Strecke, und
     * die Nachlese erstattet auch dann. Die Leitung hoert nur zu, wenn es Strecken gibt.
     *
     * <p>Die Zeit misst eine fortlaufende Uhr ({@code System.nanoTime}) und nicht die
     * Wanduhr: Eine Zeitumstellung oder ein Abgleich mitten im Lauf verfaelschte sonst die
     * Bestzeit.
     */
    private void richteRennenEin() {
        // Die Leihgaben IMMER - auch ohne Strecke: Ein Absturz kann eine Elytra hinterlassen
        // haben, und die geht beim Beitreten zurueck.
        leihgaben = new Leihgaben(sprache, getLogger());
        getServer().getPluginManager().registerEvents(leihgaben, this);
        leihgaben.raeumeAlle(getServer().getOnlinePlayers(), getServer().getWorlds());
        Rennbuch rennbuch = new Rennbuch(rennablage, rennliste.verzeichnis(), rennliste.werte(),
                kasse, kosmetikablage, () -> wirtschaft.werte().muenzhaus().kosmetik(), zug,
                () -> wirtschaft.werte().zeit().zone(), uhr);
        Regattabuch regattabuch = new Regattabuch(rennablage, rennliste.verzeichnis(),
                rennliste.plan(), kasse, zug, () -> wirtschaft.werte().zeit().zone(), uhr);
        rennleitung = new Rennleitung(rennbuch, regattabuch, eigeneWelt(rennliste.welt()),
                sprache, Rennleitung.Werft.ueberBukkit(this), (schlag, abstand) -> {
                    BukkitTask aufgabe = getServer().getScheduler()
                            .runTaskTimer(this, schlag, abstand, abstand);
                    return aufgabe::cancel;
                }, () -> System.nanoTime() / 1_000_000L, uhr, Rennleitung::spieleKlang,
                Rennleitung::istStartknopf, wer -> getServer().getPlayer(wer),
                getServer()::getOnlinePlayers, Spielername::von, new java.util.Random(),
                getLogger(), leihgaben);
        // Der Weltwechsel an den Start geht ueber die Reise [08.12.2026, F3]. Sie entsteht
        // erst spaeter, darum wird das Feld beim Aufruf gelesen.
        rennleitung.gibWeltwechsel((wer, ort, name) -> {
            if (reise == null) {
                wer.teleport(ort);
            } else {
                reise.fuehre(wer, ort, name, null, Reise.FREI);
            }
        });
        // Klappscheiben und Bestenlisten-Tafeln [06.12.2026]: rennen.schiessen, rennen.tafeln
        // und die tafel-Zeilen der Strecken.
        List<String> aushangKlagen = new ArrayList<>();
        Rennaushang.Einstellung aushang = Rennaushang.ausKonfiguration(getConfig(),
                aushangKlagen);
        aushangKlagen.forEach(getLogger()::severe);
        rennleitung.stelleSchiessregel(aushang.schiessen());
        // Konfetti im Ziel [A33] - dieselbe Stelle wie am Ende der Jagd; [A34] fuer alle
        // sichtbar, der Ort des Ziels ist ohnehin bekannt.
        rennleitung.gibZielhaken(wer -> wirfKonfetti(wer, false));
        // Verdienst-Ereignis bootsrennen [J44]: jeder im Ziel eines abgerechneten Rennens.
        rennleitung.gibRennlohn((wer, da) -> verdieneEreignis(wer, da, "bootsrennen"));
        rennaushang = new Rennaushang(eigeneWelt(rennliste.welt()), rennbuch, sprache,
                Spielername::von, aushang, getLogger());
        if (rennaushang.hatTafeln()) {
            getServer().getPluginManager().registerEvents(rennaushang, this);
            rennleitung.nachZiel(rennaushang::erneuere);
            rennaushang.stelle();
            getServer().getScheduler().runTaskTimer(this, rennaushang::schlag, 1_200L, 1_200L);
        }
        if (rennleitung.hatStrecken()) {
            getServer().getPluginManager().registerEvents(rennleitung, this);
        } else if (!rennliste.verzeichnis().leer()) {
            getLogger().severe("Rennen: " + rennliste.verzeichnis().anzahl() + " Strecken"
                    + " eingetragen, aber die Welt \"" + rennliste.welt() + "\" ist nicht"
                    + " geladen - keine ist zu fahren.");
        }
        renntakt = new Renntakt(rennbuch, regattabuch, rennleitung, terminablage, sprache, uhr,
                getServer()::getOnlinePlayers, wer -> getServer().getPlayer(wer),
                Spielername::von, getLogger());
        // Die Namenssuche findet auch einen lange Abwesenden, wie bei /funde.
        rennBefehle = new RennBefehle(rennbuch, regattabuch, rennleitung, sprache, uhr,
                Spielername::von, Spielername::kennungAuchAbwesend, getLogger());
    }

    /**
     * Stellt den Spielzeittakt und meldet seine Wache an.
     *
     * <p>Hier und nicht in {@code neulade()}: Ein in {@code neulade()} gestellter Zeitgeber
     * stuende nach zwei Neuladen dreimal da und schriebe dieselbe Spielzeit dreifach. Genau
     * deshalb sind {@code zeit.zone} und {@code zeit.takt-sekunden} nicht neuladbar - der
     * Satz aus Plan 8.7, dass ein Neuladen keinen Zeitgeber stellt, gilt ab jetzt nur noch
     * fuer das NEULADEN und nicht fuer den Start.
     *
     * <p>Nach dem Weltenbau und nach den Reisen: Der erste Takt schreibt in die Datenbank,
     * und das soll nicht mitten in das Anlegen einer Welt fallen.
     *
     * <p>Das Buch ist eine LOKALE Variable und kein Feld: Gehalten wird es von der Wache und
     * von den Befehlen, und sonst von niemandem. Als Feld blieb es beim Abschalten stehen -
     * die Wache wird dort auf {@code null} gesetzt, die Datenbank geschlossen -, und bei
     * einem Wiedereinschalten im Betrieb stuende das alte Buch mit seiner Markenkarte neben
     * dem neuen, ohne dass jemand es abgeraeumt hat.
     */
    private void richteSpielzeitEin() {
        // Die Messstelle VOR dem Buch: Das Buch haelt sie als seine Taetigkeitsquelle.
        // Ihre eine Frage ans Spiel ist der Ort eines Spielers; ein abgemeldeter hat
        // keinen, und ohne Ort zaehlt das Bewegen nicht - die sichere Richtung.
        messstelle = new Messstelle(wirtschaft, wer -> {
            Player spieler = getServer().getPlayer(wer);
            if (spieler == null) {
                return null;
            }
            Location ort = spieler.getLocation();
            return new Messstelle.Ort(ort.getWorld().getName(), ort.getX(), ort.getY(),
                    ort.getZ());
        });
        getServer().getPluginManager().registerEvents(
                new Messwache(this, messstelle), this);
        // Mit Absturzsicherung des Stapels hinter der Sperre [L44].
        Spielzeitbuch buch = new Spielzeitbuch(wirtschaft, spielzeit, messstelle, uhr,
                getLogger(), new Spielzeitstapeldatei(getDataFolder().toPath(), getLogger()));
        // Der Tagesbonus VOR der Spielzeitwache: Sie nimmt ihn in ihrem Takt mit.
        tagesbonus = new Tagesbonus(wirtschaft, bonusablage, kasse, spielzeit,
                uhr, getLogger(), zug);
        // Das Mietbuch hier und nicht in richteAblageEin: Es braucht das
        // Ladenverzeichnis aus der config.yml UND die Ablage, und die entstehen in zwei
        // verschiedenen Schritten des Starts.
        // EINE Ladenware fuer beide: Das Mietbuch leert die Truhe beim Vermieten, der
        // taegliche Lauf raeumt sie beim Ablaufen. Zwei Exemplare waeren zwei Zugaenge
        // zur selben Kiste - und eines Tages behandelt eines davon eine nicht geladene
        // Welt anders als das andere.
        Ladenware ladenware = new Ladenware(getServer(), ladenverzeichnis,
                weltschluessel(ladenwelt), getLogger());
        mietbuch = new Mietbuch(wirtschaft, ladenverzeichnis, mietablage, kasse,
                ladenware, uhr, getLogger(), zug);
        mietbuch.gibSteuersperre(steuerweiche);
        // Das Abholbuch und der taegliche Lauf [Teil C]. Beide HIER und nicht in
        // richteAblageEin: Sie brauchen das Ladenverzeichnis aus der config.yml, die
        // Ablagen und - beim Lauf - den Zugang zur Welt, und das sind drei verschiedene
        // Schritte des Starts.
        abholbuch = new Abholbuch(abholablage, uhr, getLogger());
        // Ladenware ist die einzige Stelle, die Bukkit und das Abholfach zusammenbringt.
        // Derselbe Weltschluessel wie bei LadenBefehle, aus demselben Feld: Zwei
        // Einstellungen daneben waeren eine Welt, in der gemietet, und eine andere, in
        // der geraeumt wird.
        Mietlauf mietlauf = new Mietlauf(wirtschaft, mietablage, abholablage, kasse,
                ladenware, uhr, getLogger(), zug);
        mietlauf.gibSteuersperre(steuerweiche);
        // Mietende baut die Kistenshops der Einheit ab [Nutzerentscheid 12.12.2026] -
        // EIN Exemplar fuer Lauf und Kuendigung, aus demselben Grund wie die Ladenware.
        // Die Shopablage als Halter: Sie wird erst in richteShopsEin gefuellt.
        Ladenshops ladenshops = new Ladenshops(ladenverzeichnis, weltschluessel(ladenwelt),
                () -> shopablage != null && shopablage.istGefuellt() ? shopablage : null,
                abholablage, zug, new Shopabbauwelt(getServer(), getLogger()), uhr,
                getLogger());
        mietlauf.gibLadenshops(ladenshops);
        mietbuch.gibLadenshops(ladenshops);
        ladenshopsTeam = ladenshops;
        mietbuch.gibAbholfach(abholablage);
        // Faellt ein Grund weg, gehen seine Kistenshops ebenso [I42 Nacharbeit] - dasselbe
        // Exemplar, der Raum kommt vom Buch: Stadt (aufgeben, raeumen), Grundstueck
        // (aufloesen), Parzelle (aufgeben, freigeben; nur Altbestaende).
        if (freistadtbuch != null) {
            freistadtbuch.gibShopabbau(ladenshops);
        }
        if (grundstuecksbuch != null) {
            grundstuecksbuch.gibShopabbau(ladenshops);
        }
        if (this.buch != null) {
            this.buch.gibShopabbau(ladenshops);
        }
        // Die Folge eines Besitzwechsels im Spiel [I42]: Schilder neu beschriften (auch
        // beim Chunkladen), Shops Dritter abbauen - fuer Grundstueckskauf und Parzelle.
        shopfolge = new Shopfolge(getServer(),
                () -> shopablage != null && shopablage.istGefuellt() ? shopablage : null,
                abholablage, zug, new Shopabbauwelt(getServer(), getLogger()), uhr,
                getLogger(), schildnachzug());
        getServer().getPluginManager().registerEvents(shopfolge, this);
        mietwache = new Mietwache(getServer(), mietlauf, mietbuch, abholbuch, wirtschaft,
                sprache);
        getServer().getPluginManager().registerEvents(mietwache, this);
        // DIE ANMELDUNG [Schritt 13 Teil C] - und sie steht VOR richteShopsEin, nicht
        // danach. GEMESSEN IM STARTLAUF vom 21.11.2026: Dahinter gesetzt, bekam
        // Shophandel ein null und Paper schaltete das ganze Plugin ab ("Error occurred
        // while enabling"). Keine Probe kann das sehen - sie baut den Handel selbst und
        // gibt ihm, was er braucht; die REIHENFOLGE im onEnable prueft nur ein Start.
        // Tafel 31dn haelt sie jetzt fest.
        //
        // Hier ist beides da: die Ablage aus richteAblageEin (laeuft im onEnable davor)
        // und der Halter aus Zeile 884. Die Fassung wird im AUGENBLICK gefragt und nicht
        // gemerkt - ein Neuladen kann sie aendern, und genau dann muessen alle neu
        // zustimmen.
        anmeldung = new Anmeldung(anmeldeablage, wirtschaft, uhr);
        richteShopsEin();
        Bonuswache bonuswache = new Bonuswache(tagesbonus, wirtschaft, sprache);
        getServer().getPluginManager().registerEvents(bonuswache, this);
        // Der Aufstiegslauf [Schritt 12 Teil D] - der erste Verbraucher von Rangregel.
        //
        // DER WELTSCHLUESSEL KOMMT AUS DEMSELBEN FELD wie der von ParzellenBefehle
        // (markstadt.key().asString(), siehe dort): Die Zahl, an der ein Aufstieg
        // haengt, MUSS dieselbe sein, die die Obergrenze begrenzt. Zwei Zaehlungen fuer
        // "eigene Parzellen" waeren ein Rang, der an einer Zahl haengt, die der Spieler
        // nirgends sieht - und ein neu gerechneter Schluessel ist genau die Naht, an der
        // das auseinanderlaeuft.
        //
        // markstadt ist hier nie null: Ohne sie bleibt Freimarken aus und onEnable ist
        // vorher zurueckgekehrt (siehe die severe-Zeile in ladeWelten).
        // DER RUNDGANG [Teil D] - gebaut VOR dem Aufstiegslauf, denn jener nimmt ihn als
        // fuenfte Messquelle. Das Verzeichnis steht seit ladeWelten, die Ablage seit
        // richteAblageEin.
        rundgang = new Rundgang(rundgangsablage, rundgangsstationen, uhr);
        // Rundgang als Rangbedingung ohne Stationen [Nutzer 12.12.2026: Pflicht fuer den
        // Siedler]: unerfuellbar - das muss der Betreiber beim Start lesen.
        if (rundgangsstationen.leer()) {
            for (de.freimarken.kern.Rangwerte.Stufe stufe
                    : wirtschaft.werte().raenge().leiter()) {
                if (stufe.bedingungen().containsKey(
                        de.freimarken.kern.Bedingungsart.RUNDGANG)) {
                    getLogger().severe("Rundgang: Die Rangstufe " + stufe.schluessel()
                            + " verlangt den Rundgang, aber rundgang.stationen ist leer -"
                            + " niemand erreicht sie, bis die Stationen eingetragen sind.");
                }
            }
        }
        // "Eigene Parzelle bebaut" [K44]: gezaehlt aus dem Blockbuch. Ohne Blockbuch misst
        // sie 0. [K44 Behebung] Gedeckelt an der hoechsten VERLANGTEN Zahl (Leiter,
        // Katalog, Kosmetik - bei jedem Aufruf aus den Werten, Neuladen wirkt), nicht an
        // der Obergrenze der Bedingungsart; verlangt sie niemand, wird nicht gezaehlt. Und
        // je Spieler gemerkt (blockbuch.bauzaehlung-minuten): Die Rangwache fragt jede
        // Minute, jede Zaehlung ist eine Abfrage je Parzelle im Hauptfaden.
        final String bauwelt = markstadt.key().asString();
        final de.freimarken.kern.Bauzaehlung.Merker baumerker =
                new de.freimarken.kern.Bauzaehlung.Merker(uhr);
        aufstiegslauf = new Aufstiegslauf(wirtschaft, rangablage, spielzeit, lager,
                berufsablage, kasse, rundgang, bauwelt, uhr, getLogger(),
                wer -> {
                    Blockbuchablage bauBuch = blockbuchablage;
                    if (bauBuch == null) {
                        return 0L;
                    }
                    int deckel = de.freimarken.kern.Bauzaehlung.deckel(wirtschaft.werte());
                    return baumerker.lies(wer, deckel,
                            java.time.Duration.ofMinutes(bauzaehlungMinuten()),
                            () -> de.freimarken.kern.Bauzaehlung.gesetztAufEigenen(
                                    bauBuch, lager, plan, bauwelt, wer, deckel));
                });
        // DIE RUNDGANGSWACHE nur bei vorhandenen Stationen - dieselbe Entscheidung wie
        // bei der Torwache (if hatTore()) und der Anmeldewache. Ab Werk gibt es keine
        // Station; dann hoert hier niemand zu, und kein Schritt kostet etwas.
        //
        // OHNE DIESE ZEILEN ist der ganze Rundgang unsichtbar wirkungslos: Die Ablage
        // bliebe leer, niemand saehe eine Station, und eine Rangstufe, die ihn verlangt,
        // waere unerreichbar. Tafel 31dk haelt sie.
        //
        // DIE FUEHRUNG [05.12.2026] mit ihr: Sie erfaehrt jeden Schritt in eine Station von
        // der Wache, hoert selbst nur auf das Verlassen des Servers und zeichnet die Spur
        // in einem eigenen Zeitgeber - gestellt HIER, beim Start, und nie beim Neuladen.
        // Ohne den Zeitgeber gaebe es weder Spur noch Anzeige; Tafel 31dk haelt ihn.
        //
        // DAS VERLASSEN HOERT SIE IMMER, ausserhalb des Blocks der Wache: /rundgang legt
        // auch ohne geladene Welt einen Stand an, und ohne diesen Zuhoerer bliebe er bis
        // zum Neustart liegen - je Spieler einer, und nach dem Neuverbinden veraltet.
        org.bukkit.World rundgangsort = eigeneWelt(rundgangswelt);
        rundgangsfuehrung = new Rundgangsfuehrung(rundgang, rundgangswege,
                rundgangsfuehrungswerte, rundgangsort == null ? null : rundgangsort::getPlayers,
                sprache, Rundgangsfuehrung.Hand.ueberBukkit(this, rundgangsfuehrungswerte),
                getLogger());
        getServer().getPluginManager().registerEvents(rundgangsfuehrung, this);
        Rundgangswache rundgangswache = new Rundgangswache(rundgang, rundgangsort, sprache,
                rundgangsfuehrung);
        if (rundgangswache.hatStationen()) {
            getServer().getPluginManager().registerEvents(rundgangswache, this);
            if (rundgangsfuehrung.laeuft()) {
                getServer().getScheduler().runTaskTimer(this, rundgangsfuehrung::imTakt,
                        rundgangsfuehrung.taktTicks(), rundgangsfuehrung.taktTicks());
            }
        } else if (!rundgangsstationen.leer()) {
            getLogger().severe("Rundgang: " + rundgangsstationen.anzahl() + " Stationen"
                    + " eingetragen, aber die Welt \"" + rundgangswelt + "\" ist nicht"
                    + " geladen - niemand sieht eine Station, und keine Spur fuehrt.");
        }
        rundgangBefehle = new RundgangBefehle(rundgang, rundgangsfuehrung, sprache,
                getLogger());
        // DIE SPUR VON /weg [06.12.2026]: dieselbe Hand, dieselben Werte, derselbe Takt wie
        // die Rundgangsfuehrung - und in DEREN Welt-Schluessel nicht: Die Welt kommt aus
        // wegweiser.yml (welt:). Ohne Zuhoerer bliebe ein Weg nach dem Verlassen liegen;
        // ohne Zeitgeber gaebe es nie eine Spur. Beides hier, beim Start.
        org.bukkit.World wegort = eigeneWelt(wegziele.welt());
        if (wegort == null && !wegziele.ziele().isEmpty()) {
            getLogger().severe("Wegweiser: " + wegziele.ziele().size() + " Ziele, aber die"
                    + " Welt \"" + wegziele.welt() + "\" ist nicht geladen - /weg fuehrt"
                    + " nirgends hin.");
        }
        wegfuehrung = new Wegfuehrung(wegziele.ziele(), rundgangsfuehrungswerte,
                wegort == null ? null : wegort::getPlayers, sprache,
                Rundgangsfuehrung.Hand.ueberBukkit(this, rundgangsfuehrungswerte),
                rundgangsfuehrung, getLogger());
        getServer().getPluginManager().registerEvents(wegfuehrung, this);
        if (wegfuehrung.gibtEs()) {
            getServer().getScheduler().runTaskTimer(this, wegfuehrung::imTakt,
                    wegfuehrung.taktTicks(), wegfuehrung.taktTicks());
        }
        wegBefehle = new WegBefehle(wegfuehrung, sprache);
        // DIE FUNDSTUECKE [05.12.2026]: das Buch immer - /funde fragt es auch ohne
        // Stellen -, die Wache nur bei vorhandenen Stellen, wie beim Rundgang. Die
        // Kosmetik wird beim GEBRAUCH gefragt, denn sie ist neuladbar.
        //
        // OHNE DIESE ZEILEN findet niemand etwas: Die Stellen stuenden im Verzeichnis,
        // und kein Klick und kein Schritt kaeme beim Fundbuch an.
        fundbuch = new Fundbuch(fundablage, fundliste.verzeichnis(), fundliste.werte(),
                kasse, kosmetikablage, () -> wirtschaft.werte().muenzhaus().kosmetik(), zug,
                uhr);
        Fundwache fundwache = new Fundwache(fundbuch,
                eigeneWelt(fundliste.welt()), sprache, Fundwache::spieleEffekt,
                getLogger());
        if (fundwache.hatStellen()) {
            getServer().getPluginManager().registerEvents(fundwache, this);
        } else if (!fundliste.verzeichnis().leer()) {
            getLogger().severe("Fundstuecke: " + fundliste.verzeichnis().anzahl()
                    + " Stellen eingetragen, aber die Welt \"" + fundliste.welt()
                    + "\" ist nicht geladen - keines ist zu finden.");
        }
        richteJagdEin();
        richteSpendenhalleEin();
        richteSchmiedEin();
        richteBankfachEin();
        richteWerbungEin();
        richteFigurenEin();
        richteSteuerEin();
        // Die Bahnen [08.12.2026, R0]: NACH den Figuren (Ortsmenues.melde braucht sie)
        // und nach der Steuer - je ein Aufruf, gebaut wird nur in der Methode.
        richteBahnAEin();
        richteBahnBEin();
        richteBahnCEin();
        richteBahnDEin();
        richteBahnEEin();
        richteAuktionEin(); // BAHN-H44: die einfache Auktion [H44b]
        // Die Gegner [Q45]: gegner.yml, Erstattung offener Kaempfe, Gegnerwache.
        richteGegnerEin();
        richteHochwaldEin();
        // Die Grenzen je Chunk [F40]: Trichter, Kolben, Redstone, Wesen.
        richteChunkgrenzeEin();
        // Die Runde 49 [13.12.2026, N49]: Farmschutz, Vanilla-Bosse, Ueberfaelle - NACH
        // den Gegnern, dem Hochwald und den Chunkgrenzen. Gebaut wird in den Bahnen.
        richteRunde49Ein();
        // Hilfe und Wiki [10.12.2026, F32]: hilfe: lesen, /help umlenken.
        richteHilfeEin();
        // Die Auskunft im Chat [R56 J56]: ki_assistent: lesen, offene Fragen verfallen,
        // Zustellung beim Betreten, stuendlicher Aufraeumlauf. NACH der Hilfe (Wiki-Adresse).
        richteKiAuskunftEin();
        // Die Nachricht zum Shop-Kauf: Zustellung beim Betreten, Aufraeumlauf.
        richteGeschenkboteEin();
        // Die Antworten auf Fehlerberichte: Zustellung beim Betreten.
        richteFehlerboteEin();
        // Die Rangwache [Schritt 12 Teil C/D]. OHNE DIESE ZWEI ZEILEN ist die ganze
        // Leiter unsichtbar wirkungslos: Teil A rechnet, Teil B liest, Teil C legt
        // ab - und kein Spieler merkt davon etwas. Tafel 31cr haelt sie fest.
        // DIE MENUEWACHE [21.11.2026]: Sie sagt jeden Klick in einem Menue des
        // Plugins ab und fuehrt den Befehl aus, der am geklickten Fach steht. Ohne
        // Anmeldung waere jeder Gegenstand darin eine Ware - ein Hilfetext zum
        // Herausnehmen.
        getServer().getPluginManager().registerEvents(new Menuewache(getLogger(),
                ortsmenues != null ? ortsmenues : Menuewache.Seitenwechsel.KEINER), this);
        // Die Teamablage kommt mit herein [Schritt 16a Teil A]: Das Anhaengsel wird
        // ERSETZT und nicht ergaenzt, also gibt es genau EINEN Zug, der die Rechte eines
        // Spielers setzt. Eine zweite Wache fuer die Rollen loeschte mit ihrem Zug die
        // Rangrechte - und zwar je nach Reihenfolge der Beitrittszuhoerer mal so und mal
        // anders. Gerechnet wird die vereinte Menge in Rechtebuendel.
        rangwache = new Rangwache(rangablage, teamablage, wirtschaft,
                new AnhangRechte(this), aufstiegslauf, sprache, getLogger());
        rangwache.mitgliedschaft(mitgliederstand);
        getServer().getPluginManager().registerEvents(rangwache, this);
        // DIE MELDEWACHE [Schritt 16a Teil C]. OHNE DIESE ZWEI ZEILEN ist der ganze
        // Rueckmeldeweg unsichtbar wirkungslos: Der Kern merkt sich an jeder Meldung,
        // ob der Melder die Antwort gelesen hat, die Ablage haelt es, das Buch gibt
        // es heraus - und kein Spieler merkt davon etwas. Plan 12c.3 begruendet das
        // Meldewesen mit genau dieser Rueckmeldung.
        //
        // Sie wird AUCH bei abgeschaltetem Meldewesen angemeldet, anders als die
        // Anmeldewache: Was vor dem Abschalten gemeldet und danach erledigt wurde,
        // soll seinen Melder noch erreichen. /melden verschwindet, die Antwort nicht.
        meldewache = new Meldewache(new Meldebuch(meldeablage,
                () -> wirtschaft.werte().melden(), MeldungBefehle.RECHT), sprache,
                Spielername::von, getLogger());
        getServer().getPluginManager().registerEvents(meldewache, this);
        // DIE NAMENSWACHE [Schritt 17]. OHNE DIESE ZEILE bleibt die Tabelle
        // spielernamen leer, und die Spielerseite zeigt in jeder Liste nur Kennungen.
        // Im Spiel faellt das nie auf - das Plugin liest die Namen nicht. IMMER
        // angemeldet, ohne Schalter: Ein Name ist keine Einstellung.
        Namenswache namenswache = new Namenswache(namensablage, uhr::instant, getLogger(),
                // Der gebannte Anmeldeversuch kommt im NETZFADEN an; geschrieben
                // wird im Hauptfaden, auf derselben einen Verbindung wie alles andere.
                tat -> getServer().getScheduler().runTask(this, tat));
        getServer().getPluginManager().registerEvents(namenswache, this);
        // EINMAL NACHTRAGEN, wen der Server kennt und die Tabelle nicht - allen voran
        // Gebannte, die nie wieder beitreten und sonst auf der Bannliste nur als
        // Kennung stuenden. getOfflinePlayers baut die Liste ALLER je angemeldeten
        // Spieler; das ist hier beim Start einmal vertretbar und in einem Befehl nie
        // (siehe Spielername.kennung). Vorhandene Zeilen bleiben unberuehrt.
        namenswache.trageNach(java.util.Arrays.asList(getServer().getOfflinePlayers()));

        // KEIN GUTSCHEINCODE IM CHAT [Punkt 33, Entscheidung des Betreibers vom
        // 01.12.2026]: Ohne Schraegstrich getippt ist der Code eine Chatzeile, und die
        // lesen alle - der Befehlsfilter sieht nur Befehlszeilen. Dazu die Befehle, die
        // an viele senden (gutschein.wache-befehle, neuladbar): /me CODE loest kein
        // Chatereignis aus. VOR der Strafwache angemeldet: Beide hoeren auf LOWEST, und
        // so bricht diese zuerst ab. IMMER angemeldet, ohne Schalter: Ein verkaufter
        // Gutschein gilt auch bei geschlossenem Shop.
        getServer().getPluginManager().registerEvents(
                new Gutscheinwache(sprache, () -> wirtschaft.werte().gutschein()), this);
        // OHNE DIESE ZEILE IST TEIL B UNSICHTBAR WIRKUNGSLOS. Der Kern prueft die
        // Rechte, die Ablage haelt die Strafe, /bannliste zeigt sie - und ein
        // gebannter Spieler kommt herein, ein stummgeschalteter schreibt weiter.
        // Genau diese Art Luecke hat dieses Projekt schon viermal getroffen: eine
        // gebaute, gruen gepruefte Regel, die niemand verdrahtet hat.
        //
        // IMMER angemeldet, ohne Schalter: Es gibt keine Einstellung "keine
        // Strafen" - wer keine will, entzieht die Rechte. Eine Wache, die an einem
        // Schalter haengt, waere die Stelle, an der ein Betreiber sein Bannsystem
        // abschaltet, ohne es zu merken.
        strafwache = new Strafwache(new Strafbuch(strafablage,
                () -> wirtschaft.werte().strafen(), StrafBefehle.RECHTE,
                this::imTeam), sprache,
                () -> wirtschaft.werte().zeit().zone(), Spielername::von,
                uhr::instant, getLogger());
        getServer().getPluginManager().registerEvents(strafwache, this);
        // DIE WERBEBREMSE [D40]: NACH der Strafwache angemeldet (beide LOWEST) - eine
        // stummgeschaltete Zeile ist dann schon abgesagt, und diese Wache schweigt. OHNE
        // DIESE ZEILEN steht moderation.werbebremse in der Datei und wirkt nirgends. Die
        // Textfenster fragen sie ueber adresssperre (mitSperre an jeder Dialogeingabe).
        adresswache = new Adresswache(() -> wirtschaft.werte().werbebremse(), sprache,
                getLogger(), aufgabe -> {
                    if (isEnabled()) {
                        getServer().getScheduler().runTask(this, aufgabe);
                    }
                }, () -> getServer().getOnlinePlayers(), uhr::millis);
        getServer().getPluginManager().registerEvents(adresswache, this);
        // ZWEITKONTEN [D40]: Adresse gesalzen gehasht merken, Hinweis ans Team. OHNE
        // DIESE ZEILEN steht moderation.zweitkonten in der Datei und wirkt nirgends.
        zweitkontenwache = new Zweitkontenwache(this::adressablage,
                () -> wirtschaft.werte().zweitkonten(), this::zweitkontenSalz, sprache,
                getLogger(), aufgabe -> {
                    if (isEnabled()) {
                        getServer().getScheduler().runTask(this, aufgabe);
                    }
                }, () -> getServer().getOnlinePlayers(), Spielername::von, uhr::instant);
        getServer().getPluginManager().registerEvents(zweitkontenwache, this);
        // DAS WESENBUCH [D40]: zahme Tiere, Ruestungsstaender, Rahmen - nur protokolliert.
        getServer().getPluginManager().registerEvents(new Wesenbuch(getLogger(),
                Spielername::von), this);
        // Die Loeschfrist: eine Minute nach dem Start, dann stuendlich.
        getServer().getScheduler().runTaskTimer(this, () -> {
            int weg = zweitkontenwache.raeumeAuf();
            if (weg > 0) {
                getLogger().info("Zweitkonten: " + weg + " Eintraege nach Ablauf der Frist"
                        + " geloescht.");
            }
        }, 1_200L, 72_000L);

        // DIE ANZEIGE AM NAMEN [Plan 15 Zeile 18a, K5] - Titel und Farben in Chat,
        // Tabliste und ueber dem Kopf. OHNE DIESE ZEILEN ist jeder Kosmetikkauf eine
        // Buchung ohne Wirkung: gekauft, angelegt, und niemand sieht etwas.
        //
        // Das Team steht auf dem HAUPT-Scoreboard: Eigene Scoreboards je Spieler
        // verdraengten die Seitenleisten anderer Plugins. Weil das Haupt-Scoreboard in der
        // scoreboard.dat gespeichert wird, hat der Start die Reste eines Absturzes schon
        // ganz am Anfang von onEnable weggefegt - nur Teams mit genau unserem Muster, und
        // mit DEMSELBEN Namensschild, das hier weiterarbeitet.
        //
        // Die Chatwache hoert auf HIGH, also NACH der Strafwache und der Gutscheinwache
        // (beide LOWEST), und nur fuer Zeilen, die keine abgesagt hat. IMMER angemeldet:
        // Ein Neuladen schaltet die Orte ueber anzeige: um, ohne Neustart.
        kosmetikstand = new Kosmetikstand(kosmetikablage,
                () -> wirtschaft.werte().muenzhaus().kosmetik(), sprache, namensschild,
                getServer()::getPlayer, () -> getServer().getOnlinePlayers(), getLogger());
        kosmetikstand.gibLeihe(this::mitgliedsstufeVon);
        // [C12] Das Abzeichen: an/aus je Spieler (Mitgliedseinstellung).
        kosmetikstand.gibAbzeichenschalter(this::abzeichenAn);
        kosmetikstand.gibTitelsperre(this::titelGesperrt);
        // [C14] Anlegen/Ablegen zeichnet das gerufene Pferd neu (Begleiterwache.schmuecke).
        kosmetikstand.gibPferdNeu(wer -> {
            Begleiterwache wache = begleiterwache;
            if (wache != null) {
                wache.schmuecke(wer);
                // [C15] Das Haustier: derselbe Weg nach Anlegen, Ablegen und Beitritt.
                wache.zeichneTier(wer);
            }
        });
        getServer().getPluginManager().registerEvents(new Kosmetikwache(kosmetikstand),
                this);
        getServer().getPluginManager().registerEvents(new Chatwache(kosmetikstand,
                () -> wirtschaft.werte().muenzhaus().kosmetik().anzeige(), sprache,
                getLogger()), this);
        getLogger().info("Kosmetik am Namen: Chat, Tabliste und Kopf angemeldet.");

        // LAUFSPUR UND BEITRITTSFEUERWERK [Plan 15 Zeile 18a, K6]. OHNE DIESE ZEILEN ist
        // jeder Kauf einer Spur oder eines Feuerwerks eine Buchung ohne Wirkung.
        //
        // Beide lesen den Schnappschuss des Kosmetikstands und nie die Ablage. Die Welten
        // stehen in der config.yml als NAME und werden mit weltschluessel umgerechnet - die
        // Welt traegt ihren Schluessel, und ein Vergleich von Name und Schluessel traefe
        // nie. Die Spur zaehlt mit einer stetigen Uhr, die nicht zurueckspringt.
        //
        // Dieselbe Marke fuer Hand und Wache: Die Hand schreibt sie an jede Rakete, die
        // Wache erkennt daran deren Schaden und bricht ihn auf LOWEST ab - bevor der
        // Countdown von /warp oder der Schutz der Ruestungsstaender ihn sieht. IMMER
        // angemeldet: Ein Neuladen schaltet Welten und Drosseln ohne Neustart.
        NamespacedKey feuerwerksmarke = new NamespacedKey(this, Feuerwerkwache.MARKE);
        Effekthand effekthand = Effekthand.ueberBukkit(feuerwerksmarke);
        spurhand = effekthand;
        getServer().getPluginManager().registerEvents(new Spurwache(kosmetikstand,
                () -> wirtschaft.werte().muenzhaus().kosmetik().spur(), effekthand,
                this::weltschluessel, () -> System.nanoTime() / 1_000_000L, getLogger()),
                this);
        feuerwerkwache = new Feuerwerkwache(kosmetikstand,
                () -> wirtschaft.werte().muenzhaus().kosmetik().feuerwerk(), effekthand,
                this::weltschluessel,
                (ticks, was) -> getServer().getScheduler().runTaskLater(this, was, ticks)::cancel,
                uhr::instant, getServer()::getPlayer, feuerwerksmarke, getLogger());
        getServer().getPluginManager().registerEvents(feuerwerkwache, this);
        getLogger().info("Kosmetik: Laufspur und Beitrittsfeuerwerk angemeldet.");

        // OHNE DIESE ZEILE WAERE DIE EINSICHT EIN NEHMRECHT [Teil D]. Die drei Naehte
        // oben oeffnen fremde Behaelter; diese Wache ist die andere Haelfte von Plan
        // 12c.3 - "hinsehen duerfen, ANFASSEN NICHT". Sie sagt waehrend der Einsicht
        // jeden Klick und jedes Ziehen in einem offenen Behaelter ab, ohne Ausnahme,
        // und sie raeumt den Zustand beim Verlassen weg.
        //
        // IMMER angemeldet, ohne Schalter: Es gibt keine Einstellung "kein Einsehen" -
        // wer keines will, entzieht das Recht. Eine Wache, die an einem Schalter
        // haengt, waere die Stelle, an der ein Betreiber aus dem Einsichtsrecht ein
        // Nehmrecht macht, ohne es zu merken.
        getServer().getPluginManager().registerEvents(new Einsichtswache(
                einsichtsstand, sprache, uhr::instant), this);
        // DIE WACHE nur bei eingeschalteter Anmeldung - dieselbe Entscheidung wie bei
        // der Torwache, die ohne Tore nicht angemeldet wird. Aus heisst dann wirklich
        // aus: kein Zuhoerer am Beitritt, kein Lesen der Ablage.
        //
        // OHNE DIESE ZEILE ist die ganze Anmeldung unsichtbar wirkungslos: Die Ablage
        // bliebe leer, und weil der Bundesmarkt an genau dieser Ablage haengt, saehe
        // der Spieler nur eine Absage, die er nicht aufheben kann. Tafel 31di haelt sie.
        if (anmeldung.an()) {
            getServer().getPluginManager().registerEvents(new Anmeldewache(anmeldung,
                    new Anmeldeformular(new Formularhand(getLogger())::frage, sprache)),
                    this);
            getLogger().info("Anmeldung im Buergeramt: Fassung \"" + anmeldung.fassung()
                    + "\" - wer sie noch nicht angenommen hat, bekommt beim Beitritt das"
                    + " Formular und kann bis dahin am Bundesmarkt nicht handeln.");
        }
        // /VERKNUEPFEN [Schritt 17]: die Regel und ihr Tageslauf, HIER und vor dem
        // Takt gebaut - der Takt nimmt die Raeumung mit, der Befehl die Regel. EIN
        // Exemplar fuer beide: Zwei Regeln mit zwei Ablagen waeren zwei Wahrheiten
        // ueber denselben Code.
        //
        // Der Zufall ist ein SecureRandom - ein vorhersagbarer Code waere ein Zugang
        // zum Konto eines anderen. Die Werte werden beim Gebrauch gefragt, damit ein
        // Neuladen die Frist sofort aendert.
        verknuepfung = new Verknuepfung(verknuepfablage,
                () -> wirtschaft.werte().verknuepfung(), new SecureRandom()::nextInt,
                codegeheimnis());
        Verknuepfraeumung verknuepfraeumung = new Verknuepfraeumung(verknuepfung,
                wirtschaft, uhr, getLogger());
        // blockraeumung darf null sein - ohne Datenbank gibt es kein Blockbuch und
        // nichts zu raeumen. richteBlockbuchEin() laeuft VOR dieser Methode und hat es
        // dann gesetzt; die Reihenfolge sichert 31ai.
        spielzeitwache = new Spielzeitwache(this, buch, bonuswache, rangwache, mietwache,
                blockraeumung, truhenlauf, besuchslauf, verfallslauf,
                ladengebuehrlauf, wettbewerbswache, verknuepfraeumung, kartenlauf,
                handelsklaerung, terminwache, chroniklauf, berichtslauf, renntakt, wirtschaft,
                getLogger());
        getServer().getPluginManager().registerEvents(spielzeitwache, this);
        // [B48] Der Wochenbeste Bezwinger - gebaut in richteGegnerEin() (davor gelaufen).
        if (bezwingertakt != null) {
            spielzeitwache.fahreMit("Der Wochenbeste Bezwinger", bezwingertakt::imTakt);
        }
        richteZwischenstandEin(buch); // BAHN-H49: Spielzeit-Zwischenstand
        // BAHN-H-R49: Anmeldung der Spielzeit-Sicherung (Spielzeitwache steht, laeuft noch nicht) - direkt UEBER dieser Zeile
        spielzeitwache.starte();
        // DIE NACHSTUFUNG, und zwar NACH starte(): Jener Aufruf oeffnet die Zeitmarken
        // der Anwesenden, dieser liest Summen. Die Reihenfolge entscheidet nichts
        // Sachliches - die offenen Marken stehen erst beim naechsten Abrechnen in der
        // Tabelle -, aber sie macht den Startbericht lesbar: Erst laeuft die Zeit, dann
        // wird gestuft.
        nenneStationenOhneWort();
        nenneNachstufung();
        // Jeder Wert, den dieser Satz verspricht, steht auch darin. Eine halbe Zusage -
        // "verlangt sind mehrere Arten" ohne die Zahl - liest sich wie eine Angabe und
        // traegt keine; genau das ist der Lesezeile des Bundesmarktes passiert.
        getLogger().info(Messliste.startzeile(wirtschaft.werte().messung()));
        // spielzeitBefehle MUSS ein Feld bleiben: registriereBefehle() liest es.
        spielzeitBefehle = new SpielzeitBefehle(buch, spielzeit, wirtschaft, uhr,
                getLogger(), sprache);
    }

    /**
     * Die Datei der nachzuziehenden Shopschilder [B43]. Unlesbar: leer und nur im
     * Arbeitsspeicher - ein Schildtext ist kein Grund, das Plugin abzuschalten.
     */
    private de.freimarken.kern.Schildnachzug schildnachzug() {
        try {
            return new de.freimarken.kern.Schildnachzug(
                    getDataFolder().toPath().resolve("schild-nachzug.txt"));
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.WARNING, "schild-nachzug.txt ist nicht"
                    + " zu lesen (" + fehler.getClass().getSimpleName() + ") - offene"
                    + " Shopschilder werden in diesem Lauf nur im Speicher gemerkt.", fehler);
            return new de.freimarken.kern.Schildnachzug(null);
        }
    }

    /**
     * Plant den Startlauf der Bundschilder fuer den Takt nach dem Start [R59] - mit dem
     * Kern der Wache, oder mit {@code null}, wenn es in diesem Lauf keine Shops gibt (dann
     * sagt er nur, dass er nichts einlesen konnte).
     *
     * <p>Im Takt danach und nicht sofort: Erst dann stehen alle Welten. Dasselbe nach einem
     * Neuladen, das die Regeln des Bundesmarkts geaendert hat.
     */
    private void planeBundeinlesung(Bundeinlesung.Leser leser, Bundeinlesung.Raeumer raeumer) {
        List<String> bundortKlagen = new ArrayList<>();
        List<Bundeinlesung.Ort> bundorte = Bundeinlesung.orte(getConfig(), bundortKlagen);
        getServer().getScheduler().runTask(this, () -> {
            if (!Bundeinlesung.beimStart(
                getDataFolder().toPath(), bundorte, bundortKlagen,
                wirtschaft.werte().markt().regelkennung(), this::eigeneWelt,
                leser, raeumer,
                absage -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                        .plainText().serialize(Shoptext.anlageZeilen(sprache,
                                absage.anlage(), absage.getippteWare()).get(0)),
                    getLogger())) {
                return;
            }
            // Erst JETZT stimmt der Bericht: Der vor dem Umstellen sah noch die alten Preise.
            arbeitsbericht().forEach(getLogger()::info);
        });
    }

    /**
     * Die Kistenshops: Zwischenspeicher fuellen, Wache anmelden.
     *
     * <p><b>Das Fuellen ist die erste Zeile und muss es sein.</b> Der Zwischenspeicher
     * wirft, solange er ungefuellt ist - und zwar absichtlich, denn "hier ist kein Shop"
     * und "ich weiss es noch nicht" sind verschiedene Antworten. Eine Wache, die auf
     * einen ungefuellten Speicher angemeldet waere, haette beim ersten Blockklick
     * geworfen und den Schutz fuer alle Shops aufgehoben.
     *
     * <p>Schlaegt das Fuellen fehl, wird KEINE Wache angemeldet und der Fehler gemeldet.
     * Das ist die sichere Richtung: Ohne Wache laesst sich kein Shop anlegen und keiner
     * handeln - aber auch keiner abbauen, denn ohne die Wache greift nur der gewoehnliche
     * Bauschutz. Ein Shop in der Markthalle bleibt damit durch den {@link Ladenschutz}
     * gedeckt; einer in der Wildnis ist offen, und genau das steht in der Meldung.
     *
     * <p><b>Der {@link Shopwache.Nachtrag} ist der Taktgeber fuer das Wachsen.</b> Am
     * {@code SignChangeEvent} ist der Text noch nicht geschrieben; gewachst wird einen
     * Takt spaeter. {@code runTask} und nicht {@code runTaskLater} mit einem Takt: Der
     * naechste Takt ist genau das, was gebraucht wird, und eine Zahl waere eine Annahme
     * darueber, wie lange Bukkit mit dem Schreiben braucht.
     */
    private void richteShopsEin() {
        int gefunden;
        try {
            gefunden = shopablage.fuellen();
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.SEVERE, "Die Kistenshops sind nicht"
                    + " zu lesen - es gibt in diesem Lauf KEINE Shops: kein Anlegen,"
                    + " kein Handeln, und kein eigener Shopschutz. Was in der Markthalle"
                    + " steht, deckt weiter der Ladenschutz; ein Shop in der Wildnis ist"
                    + " offen, bis dieser Server mit lesbarer Datenbank neu startet.",
                    fehler);
            // Auch ohne Shops: Ist Altfurt neu, sagt der Startlauf, dass die Bundschilder
            // diesmal nicht eingelesen wurden und es beim naechsten Start wieder versucht.
            planeBundeinlesung(null, null);
            return;
        }
        // Offene Schildstellen in schon geladenen Chunks (Spawn) - fuer sie feuert kein
        // ChunkLoadEvent mehr. ERST HIER: vorher ist die Ablage leer, und arbeite()
        // liesse jede Zeile stehen [B43].
        if (shopfolge != null) {
            shopfolge.beimStart();
        }
        Shopware shopware = new Shopware(getServer(), getLogger());
        Shopbuch shopbuch = new Shopbuch(shopablage, shopware,
                // Die Zugriffsfrage geht an DIESELBE Wache, die ueber jeden Blockklick
                // entscheidet - siehe Shopzugriff.
                new Shopzugriff(getServer(), shopware, schutzwache),
                // Der HALTER und kein Schnappschuss: Hier stand bis zum 10.11.2026
                // wirtschaft.werte().handel().bundWort(), also das Wort beim Start - und
                // ein Neuladen wirkte nie. Seit dem Bundesmarkt am Schild braucht das
                // Buch den Stand ohnehin, denn die Ankauftafel gehoert dazu.
                wirtschaft,
                // DAS LADENRECHT DER FREISTAEDTE [Plan 16, Teil E3b]. Das Feld steht
                // hier fest: richteFreistaedteEin laeuft frueher im Start als dieser
                // Zweig. Es DARF null sein - dann gibt es in diesem Lauf keine
                // Freistaedte, und der Riegel laesst jeden Shop durch; gesagt hat das
                // der Start schon mit zwei eigenen Zeilen.
                freistadtbuch,
                // DIE MALL [Chat 27.11.2026]: "nur in der mall oder in der eigenen
                // stadt". Gefragt wird DASSELBE Verzeichnis, das der Ladenschutz
                // fragt - ein zweites hier liefe von jenem weg. Mit der Hoehe, denn
                // eine Einheit ist ein Quader und eine Halle hat Stockwerke.
                (welt, x, y, z) -> weltschluessel(ladenwelt).equals(welt)
                        && ladenverzeichnis.anDerStelle(x, y, z) != null,
                // PRIVATES BAULAND: dieselbe Quelle, die die Weltregeln fragen.
                // bauwelten() kennt je Bauwelt die Zustaendigkeit; eine ganz gebaute
                // Welt (Altfurt) zaehlt mit - dort gehoert alles dem Betreiber, und
                // ein Spielershop hat dort nichts zu suchen.
                (welt, x, z) -> {
                    var wer = bauwelten.get(welt);
                    return wer != null
                            && (wer.ganzGebaut() || wer.fuer(welt, x, z).isPresent());
                },
                getLogger());
        shopwache = new Shopwache(shopbuch, shopware, sprache,
                tat -> getServer().getScheduler().runTask(this, tat), getLogger(),
                // Auch die SHOPKISTE oeffnet die Einsicht: Dort steht Ware, und Ware
                // ist der haeufigste Streitgegenstand. Diese Wache fragt
                // Schutzwache.UEBERALL absichtlich nicht - jenes ist das Baurecht.
                spieler -> einsichtsstand.schaut(spieler.getUniqueId(),
                        uhr.instant()));
        getServer().getPluginManager().registerEvents(shopwache, this);
        // DIE BUNDSCHILDER NACH EINEM ALTFURT-EINSPIELEN [R59]: Was vorher ein Teamspieler
        // am Markt mit /shop bund einlesen tat, geschieht im ersten Takt nach dem Start -
        // aber nur, wenn der Manager eine neue Lieferung eingespielt hat (Bundeinlesung).
        // Erst hier: Der Kern braucht die Shopwache, die eben entstanden ist.
        shopwache.setzeMietflaeche((welt, x, y, z) -> weltschluessel(ladenwelt).equals(welt)
                && ladenverzeichnis.anDerStelle(x, y, z) != null);
        planeBundeinlesung(shopwache::leseStartlauf, shopwache::raeumeAlteBundshops);
        // Der HANDEL, und er wird ZULETZT gesetzt: Das Feld ist die Tuer der
        // Schutzwache, und die steht schon. Solange es null war, galt an jedem
        // Shopschild der gewoehnliche Bauschutz - also genau der Zustand, den die
        // Startmeldung oben fuer eine stumme Datenbank verspricht.
        Shophandel shophandel = new Shophandel(shopbuch, shopware, kasse,
                handelskasse, handelsklaerung::aussicht,
                // Derselbe Fund: Hier stand der Schnappschuss der Gebuehren. Und die
                // Uhr kommt dazu, weil der Tagesdeckel des Bundesmarktes den heutigen
                // Tag braucht.
                wirtschaft,
                // DIE ANMELDUNG [Teil C]: "Erst danach oeffnet sich der Bundesmarkt"
                // (Plan 10.1). Als HALTER und nicht als Antwort - gefragt wird im
                // Augenblick des Klicks, denn ein Neuladen kann die Fassung aendern.
                anmeldung, uhr, getLogger());
        shophandel.gibSteuersperre(steuerweiche);
        // DIE SHOPBESITZER-MELDUNG [13.12.2026, K44 Nacharbeit, Schema 119]: der Melder
        // haengt an der EINEN Stelle eines vollzogenen Spielershop-Handels (Shophandel).
        // Ohne diese Zeilen bliebe er STUMM - Tafel 44k-n9 haelt sie. Jede Minute schreibt
        // der Takt den Sammelstand gebuendelt im Hintergrund; gemeldet wird alle
        // shopmeldung.takt-minuten (bei jedem Takt neu gelesen) und beim Beitritt.
        shopmeldung = new Shopmeldung(new de.freimarken.kern.Shopmeldesammler(
                datenbank == null ? new de.freimarken.kern.SpeicherShopmeldungen()
                        : new de.freimarken.daten.MariaShopmeldungen(datenbank)),
                sprache, new Shopmeldung.Anwesende() {
                    @Override
                    public net.kyori.adventure.audience.Audience da(java.util.UUID wer) {
                        return getServer().getPlayer(wer);
                    }

                    @Override
                    public java.util.Collection<java.util.UUID> alle() {
                        List<java.util.UUID> da = new ArrayList<>();
                        for (Player p : getServer().getOnlinePlayers()) {
                            da.add(p.getUniqueId());
                        }
                        return da;
                    }
                }, new Shopmeldung.Faeden() {
                    @Override
                    public void hintergrund(Runnable arbeit) {
                        getServer().getScheduler().runTaskAsynchronously(
                                FreimarkenPlugin.this, arbeit);
                    }

                    @Override
                    public void haupt(Runnable arbeit) {
                        getServer().getScheduler().runTask(FreimarkenPlugin.this, arbeit);
                    }
                }, Spielername::von, this::shopmeldungTaktMinuten, getLogger());
        shophandel.gibMelder(shopmeldung);
        getServer().getPluginManager().registerEvents(shopmeldung, this);
        getServer().getScheduler().runTaskTimer(this, shopmeldung::takt, 1200L, 1200L);
        // DIE TAEGLICHE LADENGEBUEHR [Teil E6]. Hier und nicht in
        // richteFreistaedteEin: Sie braucht das Shopbuch, und das entsteht erst in
        // dieser Methode. Ohne Freistadtbuch entsteht sie gar nicht - dann gibt es
        // keine Stadt, an die ein Laden zahlen koennte.
        if (freistadtbuch != null) {
            ladengebuehrlauf = new Ladengebuehrlauf(shopbuch, shopablage, freistadtbuch,
                    weltschluessel(freistadtwelt), uhr, wirtschaft, getServer(),
                    sprache, getLogger());
            if (shopfolge != null) {
                ladengebuehrlauf.mitSchildnachzug(shopfolge::nachziehen);
            }
        }
        shopklick = new Shopklick(shophandel, sprache);
        getServer().getPluginManager().registerEvents(shopklick, this);
        getLogger().info("Kistenshops aktiv: " + gefunden + " im Speicher, "
                + Shopliste.startzeile(wirtschaft.werte().handel()));
        // Und die Ankaufstaende des Bundes - seit dem 10.11.2026 der einzige Weg, an
        // den Bund zu verkaufen. Gezaehlt wird mit der EINEN Frage danach
        // (Bundankauf.istAnkaufstand) und nicht mit einem eigenen Vergleich.
        int staende = 0;
        for (Kistenshop shop : shopablage.alle()) {
            if (Bundankauf.istAnkaufstand(shop, Handelsart.KUNDE_VERKAUFT)) {
                staende++;
            }
        }
        getLogger().info(Shopliste.bundzeile(staende, wirtschaft.werte().markt()));
        // Der Lohnriegel ueber die stehenden Bundschilder [11.12.2026] - auch beim
        // Neuladen, darum im Feld gemerkt.
        shopbuchFuerBericht = shopbuch;
        for (String zeile : arbeitsbericht()) {
            getLogger().info(zeile);
        }
        pruefeFreieTruhen(shopbuch);
        // DIE EINRICHTUNG DER STADT, und sie steht HIER am Ende des Starts: Die Wache
        // braucht die Truhenstellen (richteTruheEin, zwei Schritte vorher) UND die
        // Shops. Frueher gebaut waere sie eine Wache, die die Freie Truhe zusperrt und
        // jeden Kistenshop seinem Besitzer verschliesst.
        getServer().getPluginManager().registerEvents(new Einrichtungswache(
                weltschluessel(ladenwelt), truhenstellen, shopbuch::istShopkiste,
                sprache,
                // Und die Kisten der Stadt: Dort steht am meisten, und einer Meldung
                // aus Altfurt geht man am haeufigsten nach.
                spieler -> einsichtsstand.schaut(spieler.getUniqueId(),
                        uhr.instant()),
                // Die Kette [B3]: Was sie ERLAUBT (Mieter an seiner Truhe), geht auf.
                Schutzwache.Ortsregel.spaet(() -> ortsregeln)), this);
        getLogger().info("Einrichtungsschutz: Behaelter in "
                + weltschluessel(ladenwelt) + " bleiben zu - ausser der Freien Truhe,"
                + " den Kistenshops und den gemieteten Staenden. Der Abenteuermodus"
                + " verhindert dort das Bauen, nicht das Oeffnen; " + Schutzwache.UEBERALL
                + " oeffnet alles.");
    }

    /** Das Shopbuch fuer den Lohnriegel-Bericht beim Neuladen - null ohne Shops. */
    private Shopbuch shopbuchFuerBericht;

    /**
     * Der Bericht des Lohnriegels ueber die stehenden Bundschilder - leer ohne Shops,
     * eine Zeile bei einer Stoerung.
     */
    private List<String> arbeitsbericht() {
        if (shopbuchFuerBericht == null) {
            return List.of();
        }
        try {
            return shopbuchFuerBericht.arbeitsbericht();
        } catch (RuntimeException stoerung) {
            getLogger().log(Level.WARNING, "Lohnriegel: die Bundschilder sind nicht"
                    + " lesbar", stoerung);
            return List.of("Lohnriegel: die Bundschilder sind nicht lesbar ("
                    + stoerung.getClass().getSimpleName() + ").");
        }
    }

    /**
     * Prueft, ob an einer Freien Truhe ein SHOPSCHILD haengt.
     *
     * <p><b>Ein Bundschild an der Gemeinschaftstruhe waere ein Stand, der die Ware aller
     * verkauft</b>, ein Spielerschild einer, der sie auf ein eigenes Konto verkauft.
     * Beides ist kein Spielerloch - ein Schild stellt nur auf, wer dort bauen darf -,
     * aber es ist eine Falle fuer den Betreiber: In die Freie Truhe legt jeder hinein,
     * und was darin liegt, waere dann verkaeuflich.
     *
     * <p><b>HIER und nicht in {@link #richteTruheEin}</b>: Dort sind die Shops noch nicht
     * gelesen - sie entstehen in {@link #richteShopsEin} -, und eine Pruefung gegen einen
     * leeren Zwischenspeicher findet nie etwas. Sie waere eine Zeile, die immer schweigt,
     * und das ist schlimmer als keine.
     *
     * <p><b>Gefragt wird mit {@code anDerKiste} und NICHT mit {@code istShopkiste}</b>:
     * Jene gibt bei stummer Datenbank eine LEERE Liste ("erfinde keinen Besitzer"), diese
     * ein {@code true} ("schuetze die Kiste"). Mit der zweiten Frage klagte ein
     * Datenbankausfall ueber JEDE eingetragene Stelle - und eine Klage ueber etwas, das
     * nicht da ist, nimmt der Leser beim naechsten Mal nicht mehr ernst.
     *
     * <p>Eine Doppelkiste steht mit BEIDEN Haelften in {@code freie-truhe.truhen}, und
     * ein Shopschild haengt an genau einer davon - gefragt wird darum je Stelle und nicht
     * je Truhe.
     */
    private void pruefeFreieTruhen(Shopbuch shopbuch) {
        if (truhenstellen == null) {
            return;
        }
        for (Blockort stelle : truhenstellen.alle()) {
            for (Kistenshop shop : shopbuch.anDerKiste(stelle.welt(), stelle.x(),
                    stelle.y(), stelle.z())) {
                getLogger().severe("An der Freien Truhe bei " + stelle.welt() + " "
                        + stelle.x() + "/" + stelle.y() + "/" + stelle.z()
                        + " haengt ein " + (shop.demBund() ? "BUNDSCHILD" : "SHOPSCHILD")
                        + " bei " + shop.schildX() + "/" + shop.schildY() + "/"
                        + shop.schildZ() + ". Damit wird die Gemeinschaftsware verkauft:"
                        + " Jeder legt hinein, einer verkauft. Entweder das Schild"
                        + " abbauen oder die Stelle aus " + Truhenverzeichnis.PFAD_TRUHEN
                        + " nehmen.");
            }
        }
    }

    /**
     * Eine ganze Zahl unter datenbank.* [L44], roh gelesen - ausserhalb des Bereichs oder als
     * Text gilt die Vorgabe, und das Protokoll sagt es. Fehlt die Zeile, gilt sie stumm.
     */
    private int startzahlL44(String pfad, int vorgabe, int kleinste, int groesste) {
        Object roh = getConfig().get(pfad);
        if (roh == null) {
            return vorgabe;
        }
        Integer zahl = Datenbank.startzahl(roh, kleinste, groesste);
        if (zahl == null) {
            getLogger().warning(pfad + ": \"" + roh + "\" ist keine ganze Zahl von "
                    + kleinste + " bis " + groesste + " - es gilt " + vorgabe + ".");
            return vorgabe;
        }
        return zahl;
    }

    /**
     * Baut Lager und Kasse auf.
     *
     * @return {@code false}, wenn eine eingetragene Datenbank nicht erreichbar ist - dann
     *         soll das Plugin nicht starten
     */
    private boolean richteAblageEin(long startguthaben) {
        String url = getConfig().getString("datenbank.url", "").trim();

        if (url.isEmpty()) {
            fluechtig = true;
            lager = new SpeicherLager();
            kasse = new SpeicherKasse(startguthaben);
            // Die Staedtekasse mit 0 - siehe das Feld stadtkasse.
            stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
            // Die Goldmark ebenfalls mit 0, und hier ohne eigene Tabellen: Im
            // Arbeitsspeicher ist jede Kasse ohnehin eine eigene Karte, und das ist
            // kein Unterschied in der Sache - getrennt sind sie so und so.
            goldkasse = new Goldkasse(new SpeicherKasse(0L));
            // Braucht keine Uhr: Der Tag kommt mit dem Zuschlag herein und bei lies() von
            // aussen. Eine Uhr hier waere eine zweite Quelle fuer die Tagesgrenze.
            spielzeit = new SpeicherSpielzeit();
            bonusablage = new SpeicherBonus();
            // Braucht keine Uhr: Der Tag kommt bei jedem Aufruf von aussen herein.
            // Dass diese Fassung beim Neustart alles vergisst, kostet hier GELD - jeder
            // Spieler hat danach wieder sein gratis Los. Die Warnung darunter nennt es
            // nicht eigens; fuer einen Server, auf dem Geld zaehlt, ist die
            // MariaDB-Fassung ohnehin die einzige richtige.
            losablage = new SpeicherLose();
            // Braucht keine Uhr: Der Lauf kommt bei jedem Aufruf von aussen herein.
            // Dass diese Fassung beim Neustart alles vergisst, kostet hier mehr als bei
            // den anderen: Ein Neustart MITTEN IM FENSTER loescht Punkte UND
            // Anmeldungen, und die Startgelder sind dann abgebucht und der Topf weg.
            wettbewerbsablage = new SpeicherWettbewerb();
            terminablage = new SpeicherTermine();
            chronikablage = new SpeicherChronik();
            berichtsablage = new SpeicherBericht();
            // Braucht keine Uhr: Beginn und Ende kommen mit dem Vertrag herein.
            mietablage = new SpeicherMiete();
            // Braucht ebenfalls keine Uhr: Der Zeitpunkt kommt beim Einlegen herein.
            // Dass diese Fassung beim Neustart alles vergisst, ist hier schwerer zu
            // verkraften als bei den anderen - ein vergessenes Abholfach ist verlorener
            // Besitz. Die Warnung darunter nennt es.
            abholablage = new SpeicherAbholfach();
            // Dass diese Fassung beim Neustart alles vergisst, ist beim Blockbuch leicht
            // zu verkraften: Es ist ein Protokoll und kein Besitz. Fuer einen Probelauf
            // ist es trotzdem die richtige Fassung - der Befehl und das Aufraeumen laufen
            // durch GENAU denselben Code wie mit Datenbank.
            blockbuchablage = new SpeicherBlockbuch();
            behaelterbuch = new de.freimarken.kern.SpeicherTruhenbuch();
            // Dass diese Fassung beim Neustart alles vergisst, heisst bei der Freien
            // Truhe: Nach einem Neustart darf jeder noch einmal seine Tagesmenge nehmen.
            // Fuer einen Probelauf ist das tragbar - verloren ist nichts, nur verschenkt.
            truhenablage = new SpeicherTruhe();
            // Derselbe Zwischenspeicher wie mit Datenbank, nur mit einer anderen
            // Wahrheit darunter: So laeuft der Betrieb durch GENAU denselben Code, ob
            // eine Datenbank da ist oder nicht. Eine Fassung ohne Zwischenspeicher waere
            // ein zweiter Weg zu der Frage, wo ein Shop haengt.
            shopablage = new ZwischenspeicherShops(new SpeicherShops());
            // Dieselbe Bauart wie bei den Shops, und aus demselben Grund: Der Betrieb
            // laeuft durch GENAU denselben Code, ob eine Datenbank da ist oder nicht.
            grundstuecksablage =
                    new ZwischenspeicherGrundstuecke(new SpeicherGrundstuecke());
            zug = new Speicherzug();
            // Braucht ebenfalls keine Uhr: Der Zeitpunkt kommt im Antrag von aussen.
            berufsablage = new ZwischenspeicherBerufe(new SpeicherBerufe());
            berufsstufenablage = new de.freimarken.kern.SpeicherBerufsstufen();
            werkzeugablage = new de.freimarken.kern.SpeicherWerkzeuge();
            namensmerker = new de.freimarken.kern.SpeicherNamensmerker();
            // Braucht ebenfalls keine Uhr: Der Zeitpunkt kommt im Antrag von
            // aussen. Dass diese Fassung beim Neustart alles vergisst, ist beim
            // Rang leicht zu verkraften: Verloren ist nichts, was jemand gekauft
            // hat - er steigt wieder auf, sobald der Takt misst, denn die
            // Bedingungen liegen in der Spielzeit und im Besitz und nicht hier.
            rangablage = new SpeicherRaenge();
            // Die Teamrollen - fluechtig, und das ist hier SCHLIMMER als beim Rang. Ein
            // verlorener Rang wird vom naechsten Takt wieder gemessen; eine verlorene
            // Rolle ist weg, weil sie nicht gemessen, sondern gegeben wird. Nach einem
            // Neustart hat kein Moderator mehr Rechte, und er haelt das fuer einen
            // Fehler des Plugins. Die Warnung darunter sagt es.
            teamablage = new SpeicherTeam();
            // Die Meldungen - fluechtig, und das ist hier das SCHLIMMSTE von allen.
            // Eine Rolle kann ein Verwalter neu vergeben; eine verlorene Meldung ist
            // der Vorfall, den der Melder gesehen hat und der Moderator nie. Der
            // Melder hat gemeldet, nichts geschah, und er meldet nicht wieder -
            // genau der Zustand, gegen den Plan 12c.3 die Rueckmeldung gesetzt hat.
            meldeablage = new SpeicherMeldungen();
            fehlerablage = new de.freimarken.kern.SpeicherFehlerberichte();
            // Die Strafen - fluechtig, und das ist die SCHLIMMSTE Richtung dieser
            // ganzen Liste: Ein Neustart entsperrt jeden gebannten Spieler. Ein
            // Server, der einen Wiederholungstaeter dauerhaft bannt und ihn am
            // naechsten Morgen wieder hereinlaesst, hat keine Moderation - er hat
            // eine Geste. Und niemand merkt es, denn der Bann war ja erfolgreich.
            strafablage = new SpeicherStrafen();
            // Die Annahme der Regeln - fluechtig. Das ist hier teurer als beim Rang:
            // Nach jedem Neustart muss jeder erneut zustimmen, und ein NACHWEIS der
            // Zustimmung ist weg. Die Warnung darunter sagt es; wer die Zustimmung als
            // Nachweis braucht, braucht eine Datenbank.
            anmeldeablage = new SpeicherAnmeldungen();
            // Die Spielernamen [Schritt 17] - fluechtig, und das ist hier billig: Ohne
            // Datenbank gibt es keine Spielerseite, die sie lesen koennte, und der
            // naechste Beitritt schreibt den Namen ohnehin neu.
            namensablage = new SpeicherSpielernamen();
            // Die Verknuepfungscodes [Schritt 17] - fluechtig, und damit wirkungslos:
            // Die Spielerseite liest die Datenbank, und ohne sie sieht sie keinen Code.
            // /verknuepfen antwortet trotzdem gleich, damit sich der fluechtige Betrieb
            // nicht anders verhaelt; die Warnung darunter sagt es.
            verknuepfablage = new SpeicherVerknuepfungen();
            // Die Freischaltungen und Gutscheine [Plan 12b.7] - fluechtig, und damit
            // fuer den Manager unsichtbar: Er liest den Beleg aus der Datenbank und
            // saehe keinen. Die Warnung darunter sagt es.
            freischaltablage = new SpeicherFreischaltungen();
            // Die Kosmetik [Plan 15 Zeile 18a] - fluechtig, und das ist gekaufte Ware,
            // die nach dem Neustart weg ist. Die Goldmark, mit der sie bezahlt wurde,
            // ist es ohne Datenbank aber ebenso; die erste Warnung darunter sagt es fuer
            // alle Guthaben zusammen.
            kosmetikablage = new SpeicherKosmetik();
            // Der Rundgangsfortschritt - fluechtig. Leichter zu verkraften als die
            // Anmeldung: Verloren ist kein Nachweis, sondern ein Weg, den man noch
            // einmal gehen kann. Wer den Rundgang als Rangbedingung gesetzt hat, sollte
            // es trotzdem wissen - ohne Datenbank steigt dann niemand dauerhaft auf.
            rundgangsablage = new SpeicherRundgang();
            // Die Fundstuecke [05.12.2026] - fluechtig, und das kostet Geld: Nach einem
            // Neustart zahlt jeder Fund noch einmal. Die Warnung darunter sagt es.
            fundablage = new SpeicherFunde();
            // Die Rennen [05.12.2026] - ebenso fluechtig, und auch das kostet Geld: Nach
            // einem Neustart zahlt jedes erste Ziel noch einmal, und das Startgeld eines
            // angemeldeten Bootsrennens kommt nie zurueck. Die Warnung darunter sagt es.
            rennablage = new SpeicherRennen();
            // Die Schnitzeljagd [06.12.2026] - ebenso fluechtig: Nach einem Neustart ist die
            // Ziehung neu, und "geschafft" zahlt noch einmal. Die Warnung darunter sagt es.
            jagdablage = new SpeicherJagd();
            // Die Grundsteuer [06.12.2026] - ebenso fluechtig. Die Warnung darunter sagt es.
            steuerablage = new de.freimarken.kern.SpeicherSteuer();
            // Die Bankfaecher [07.12.2026, C3] - ebenso fluechtig: Nach einem Neustart sind
            // gemietete Faecher und ihr Inhalt weg. Ohne Datenbank nur fuer Proben.
            bankfachablage = new de.freimarken.kern.SpeicherBankfaecher();
            // Die Marktwerbung [07.12.2026, C4] - ebenso fluechtig: Nach einem Neustart ist
            // bezahlte Werbung weg. Ohne Datenbank nur fuer Proben.
            werbeablage = new de.freimarken.kern.SpeicherWerbung();
            // Heimatpunkte und Warps [07.12.2026] - ebenso fluechtig, und das kostet Geld:
            // Nach einem Neustart sind gekaufte Plaetze weg. Die Warnung darunter sagt es.
            heimatablage = new de.freimarken.kern.SpeicherHeimat();
            // Verzierungsmuster [07.12.2026] - ebenso fluechtig: Nach einem Neustart sind
            // bezahlte Freischaltungen weg.
            verzierungsablage = new de.freimarken.kern.SpeicherVerzierungen();
            // Bundesprojekte [07.12.2026] - ebenso fluechtig, aber OHNE einseitigen
            // Geldverlust: Das Guthaben liegt hier ebenso nur im Speicher, ein Neustart setzt
            // Projekte, Spendensummen UND Konten zusammen zurueck. Die Warnung darunter sagt es.
            bundesprojektablage = new de.freimarken.kern.SpeicherBundesprojekte();
            // Die Ausbaustufen [C1] - ebenso fluechtig: Nach einem Neustart steht jede
            // Stadt wieder auf Stufe 1, das Geld ist weg.
            ausbauablage = new de.freimarken.kern.SpeicherAusbau();
            // Dieselbe Bauart wie bei den Shops: derselbe Zwischenspeicher, nur mit
            // einer anderen Wahrheit darunter.
            wolkenstaende = new ZwischenspeicherWolken(new SpeicherWolken());
            getLogger().warning("Keine Datenbank eingetragen: Parzellen, Guthaben und das"
                    + " Abholfach gelten nur bis zum naechsten Neustart.");
            getLogger().warning("Und die FUNDSTUECKE: Wer was gefunden hat, liegt nur im"
                    + " Speicher - nach einem Neustart zahlt jeder Fund noch einmal.");
            getLogger().warning("Und die RENNEN: Bestzeiten und erste Ziele liegen nur im"
                    + " Speicher - nach einem Neustart zahlt jedes erste Ziel noch einmal, und"
                    + " das Startgeld eines angemeldeten Bootsrennens ist verloren.");
            getLogger().warning("Und die SCHNITZELJAGD: Ziehung, Laeufe und Zahlungen liegen"
                    + " nur im Speicher - nach einem Neustart zahlt \"geschafft\" noch einmal.");
            getLogger().warning("Und die HEIMATPUNKTE: Punkte, Warps und gekaufte Plaetze"
                    + " liegen nur im Speicher - nach einem Neustart sind sie weg, auch die"
                    + " bezahlten Plaetze.");
            getLogger().warning("Und die BUNDESPROJEKTE: Projekte, Spendensummen und offene"
                    + " Erstattungsmeldungen liegen nur im Speicher - nach einem Neustart sind"
                    + " sie weg, ebenso wie das Guthaben, von dem gespendet wurde.");
            // Die neuen Ablagen [08.12.2026, Gutachten last]: je eine Zeile, die Bankfaecher
            // zuerst - dort gehen GEGENSTAENDE verloren, nicht nur Geld.
            getLogger().warning("Und die BANKFAECHER: Gemietete Faecher liegen nur im"
                    + " Speicher - Gegenstaende im Fach sind nach einem Neustart weg, die"
                    + " bezahlte Miete ebenso.");
            getLogger().warning("Und die BERUFSSTUFEN: Gekaufte Stufen liegen nur im Speicher"
                    + " - nach einem Neustart sind sie weg, das Geld auch.");
            getLogger().warning("Und die SPEZIALWERKZEUGE: Kauf, Abnutzung und Besitzer liegen"
                    + " nur im Speicher - nach einem Neustart ist jedes gekaufte Stueck"
                    + " unbekannt und wirkt nicht mehr.");
            getLogger().warning("Und die VERZIERUNGEN: Freigeschaltete Muster liegen nur im"
                    + " Speicher - nach einem Neustart sind sie weg, das Geld auch.");
            getLogger().warning("Und die WERBUNG: Bezahlte Aushaenge liegen nur im Speicher"
                    + " - nach einem Neustart sind sie weg, das Geld auch.");
            getLogger().warning("Und der AUSBAU der Freistaedte: Nach einem Neustart steht"
                    + " jede Stadt wieder auf Stufe 1, das Geld ist weg.");
            getLogger().warning("Und die NAMENSMERKER des Umbenennens: Nach einem Neustart"
                    + " ist das freie erste Umbenennen wieder frei.");
            getLogger().warning("Und die GRUNDSTEUER: Erhobene Wochen und Schulden liegen nur"
                    + " im Speicher - nach einem Neustart ist jede Schuld vergessen, und der"
                    + " erste Lauf erhebt erst ab der naechsten Woche.");
            getLogger().warning("Und die MELDUNGEN: Ein Neustart wirft jede offene"
                    + " Meldung weg. Der Melder hat gemeldet, nichts geschah, und er"
                    + " meldet nicht wieder - das ist der Zustand, gegen den das"
                    + " Meldewesen gebaut ist.");
            getLogger().warning("Auch die TEAMROLLEN: Nach einem Neustart hat niemand"
                    + " mehr eine, und ein Moderator ohne Rechte haelt das fuer einen"
                    + " Fehler. Eine Rolle wird gegeben und nicht gemessen - kein Takt"
                    + " holt sie zurueck.");
            getLogger().warning("Und /verknuepfen: Die Codes liegen nur im Speicher, die"
                    + " Spielerseite liest die Datenbank - kein Code laesst sich dort"
                    + " einloesen.");
            getLogger().warning("Und der SHOP OHNE ABO: Freischaltungen und Gutscheine"
                    + " liegen nur im Speicher. Der Manager liest seinen Beleg aus der"
                    + " Datenbank und sieht hier keinen, und ein Neustart wirft jeden"
                    + " offenen Gutschein weg.");
            getLogger().warning("Zum Festhalten datenbank.url in plugins/"
                    + getName() + "/config.yml ausfuellen.");
            return true;
        }

        try {
            datenbank = new Datenbank(url,
                    getConfig().getString("datenbank.benutzer", ""),
                    getConfig().getString("datenbank.passwort", ""));
            // Die gemeinsame Verbindung gehoert DIESEM Faden [F13, Pruefer 11 Befund 1]:
            // Strafwache (Anmeldung, Chat) liest von Nebenfaeden und bekommt dort die
            // lesende Verbindung, statt die gemeinsame unter einer Transaktion zu schliessen.
            datenbank.setzeHauptfaden(Thread.currentThread());
            // BAHN-L44: Schemafrist und Lesewiederholung aus der config.yml, nur beim Start.
            datenbank.setzeSchemafrist(startzahlL44("datenbank.schema-frist-sekunden",
                    600, 5, 86_400));
            datenbank.setzeLesewiederholung(startzahlL44("datenbank.lese-versuche", 2, 1, 5),
                    startzahlL44("datenbank.lese-abstand-ms", 100, 0, 2_000));
            datenbank.migriere();
            // ZwischenspeicherLager um das MariaLager: darfBauen laeuft bei jedem gesetzten
            // und abgebauten Block, und das darf keine Abfrage ueber das Netz werden.
            ZwischenspeicherLager besitz =
                    new ZwischenspeicherLager(new MariaLager(datenbank));
            lager = besitz;
            kasse = new MariaKasse(datenbank, startguthaben);
            // DIESELBE Tabelle, nur ohne Startguthaben - siehe das Feld stadtkasse.
            stadtkasse = new Stadtkasse(new MariaKasse(datenbank, 0L));
            // UND EIGENE TABELLEN fuer die Goldmark, anders als bei der
            // Staedtekasse: Es ist eine andere WAEHRUNG. Die Begruendung in ganzer
            // Laenge steht an Kassentabellen und am Schemaschritt 32.
            goldkasse = new Goldkasse(
                    new MariaKasse(datenbank, 0L, Kassentabellen.GOLDMARK));
            // KEIN Zwischenspeicher darum: Fortschreiben ist additiv, und ein
            // zwischengespeicherter additiver Schreibzug ist entweder verloren oder
            // doppelt. Gelesen wird nur auf Befehl, also auch nichts zu sparen.
            spielzeit = new MariaSpielzeit(datenbank);
            bonusablage = new MariaBonus(datenbank);
            // KEIN Zwischenspeicher: Gezaehlt wird AUFSCHLAGEND, und ein
            // zwischengespeicherter aufschlagender Schreibzug ist entweder verloren oder
            // doppelt - dieselbe Begruendung wie bei der Spielzeit. Gelesen wird nur auf
            // Befehl, also auch nichts zu sparen.
            losablage = new MariaLose(datenbank);
            // KEIN Zwischenspeicher: Die Punkte werden aufschlagend geschrieben, und ein
            // zwischengespeicherter aufschlagender Schreibzug ist entweder verloren oder
            // doppelt. Gelesen wird je Fang und einmal je Abrechnung - nichts zu sparen.
            wettbewerbsablage = new MariaWettbewerb(datenbank);
            terminablage = new MariaTermine(datenbank);
            chronikablage = new MariaChronik(datenbank);
            // KEIN Zwischenspeicher: Gelesen wird auf Befehl und - ab Teil C - einmal je
            // Tageslauf. Ein Zwischenspeicher haette hier nichts zu sparen und waere ein
            // zweiter Ort fuer die Frage, wem ein Laden gehoert.
            mietablage = new MariaMiete(datenbank);
            // KEIN Zwischenspeicher: Gelesen wird auf Befehl und einmal je Beitritt, und
            // die Inhaltsspalte haelt bis zu ein Megabyte je Zeile. Ein Zwischenspeicher
            // darueber waere viel Arbeitsspeicher fuer nichts - und ein zweiter Ort fuer
            // Besitz.
            abholablage = new MariaAbholfach(datenbank);
            // KEIN Zwischenspeicher: Dies ist die groesste Tabelle des Projekts und ein
            // reiner Schreibpfad. Gelesen wird auf Befehl, also auch nichts zu sparen -
            // und ein Zwischenspeicher darueber waere eine zweite Wahrheit ueber ein
            // Protokoll. Gesammelt wird VOR der Ablage, in Blockbuch.
            blockbuchablage = new MariaBlockbuch(datenbank);
            behaelterbuch = new de.freimarken.daten.MariaTruhenbuch(datenbank);
            // KEIN Zwischenspeicher: Gefragt wird zweimal je Truhengriff (beim Oeffnen
            // und beim Schliessen), und geschrieben wird AUFSCHLAGEND - ein
            // zwischengespeicherter aufschlagender Schreibzug ist entweder verloren oder
            // doppelt. Dieselbe Begruendung wie bei der Spielzeit.
            truhenablage = new MariaTruhe(datenbank);
            // ZWISCHENSPEICHER, und hier ist er keine Ersparnis, sondern die Sache:
            // betroffen() fragt bei JEDER Explosion fuer JEDEN Block und bei jedem
            // Trichtertakt, ob dort ein Shop haengt. Eine Datenbankabfrage an dieser
            // Stelle waere derselbe Fehler, den QuickShop #2165 mit einem Puffer von drei
            // Minuten Verfallszeit zu loesen versuchte - und dessen veraltete Antwort war
            // genau die Luecke. Dieser hier ist eine VOLLSTAENDIGE Kopie ohne
            // Verfallszeit: Es gibt keinen Augenblick, in dem er etwas Falsches sagt.
            shopablage = new ZwischenspeicherShops(new MariaShops(datenbank));
            // VOLLSTAENDIG und ohne Verfall, wie die Shops - und mit einer Obergrenze,
            // die aus der Weltgeometrie folgt: 399 Felder zu 256 Zellen. Die Rechnung
            // steht an ZwischenspeicherGrundstuecke.
            grundstuecksablage =
                    new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank));
            // DIESELBEN zwei Zwischenspeicher: Neue leerte er, und die benutzten behielten
            // nach einem Wurf Zeilen, die es nie gab.
            Datenbankzug datenbankzug =
                    new Datenbankzug(datenbank, besitz, grundstuecksablage);
            zug = datenbankzug;
            berichtsablage = new MariaBericht(datenbank, zug);
            // KEIN Zwischenspeicher: /beruf ist kein heisser Lesepfad. Mit Teil E, wenn
            // jeder Verdienst den Beruf fragt, wird das neu bedacht - und dann als eigene
            // Schicht wie ZwischenspeicherLager, nicht als Feld hier drin.
            // ZwischenspeicherBerufe darum: Seit Teil E fragt der Verdienst bei JEDEM
            // abgebauten und JEDEM gesetzten Block, welche Berufe ein Spieler haelt. Eine
            // Datenbankabfrage je Block waere derselbe Fehler, den der Zwischenspeicher
            // vor dem Lager schon geloest hat. Dass ein /beruf waehlen sofort wirkt,
            // besorgt dessen Leerung bei jedem Schreibzug - und weil /beruf durch
            // DIESELBE Ablage geht, kann das nicht auseinanderlaufen.
            berufsablage = new ZwischenspeicherBerufe(new MariaBerufe(datenbank));
            berufsstufenablage = new de.freimarken.daten.MariaBerufsstufen(datenbank);
            werkzeugablage = new de.freimarken.daten.MariaWerkzeuge(datenbank);
            namensmerker = new de.freimarken.daten.MariaNamensmerker(datenbank);
            // KEIN Zwischenspeicher: Gelesen wird einmal je Beitritt und einmal je
            // Taktschlag - dafuer lohnt keine zweite Wahrheit ueber den Rang.
            // Geschrieben wird gegen einen erwarteten Stand, und ein
            // zwischengespeicherter Vergleichswert waere genau der veraltete Stand,
            // den dieser Riegel abweisen soll.
            rangablage = new MariaRaenge(datenbank);
            // KEIN Zwischenspeicher, aus demselben Grund wie beim Rang - und mit einem
            // strengeren daneben: Eine gemerkte Rollenliste waere eine zweite Wahrheit
            // darueber, wer moderieren darf, und ein Entzug wirkte erst nach ihrem
            // Ablauf. Genau in dieser Zeit ist der Grund fuer den Entzug noch frisch.
            teamablage = new MariaTeam(datenbank);
            // KEIN Zwischenspeicher, aus demselben Grund wie beim Team - und mit
            // einem eigenen daneben: Der Riegel gegen zwei Moderatoren an derselben
            // Meldung steht in der WHERE-Bedingung des UPDATE. Ein
            // Zwischenspeicher davor liesse beide denselben Stand lesen, und dann
            // greift der Riegel erst beim Schreiben - also richtig, aber die Liste
            // hat sie vorher beide als offen gezeigt.
            meldeablage = new MariaMeldungen(datenbank);
            fehlerablage = new de.freimarken.daten.MariaFehlerberichte(datenbank);
            // KEIN Zwischenspeicher, und hier mit dem strengsten Grund: Ein
            // gemerkter Stand, der nach dem Aufheben die alte Zeile haelt, ist eine
            // Sperre, die weiterwirkt, nachdem sie zurueckgenommen wurde. Der Riegel
            // gegen zwei gleichzeitige Aufhebungen steht in der WHERE-Bedingung.
            strafablage = new MariaStrafen(datenbank);
            // KEIN Zwischenspeicher, aus demselben Grund wie beim Rang - und hier noch
            // strenger: Ein gemerktes "hat zugestimmt" waere eine zweite Wahrheit ueber
            // einen Nachweis.
            anmeldeablage = new MariaAnmeldungen(datenbank);
            // KEIN Zwischenspeicher: Das Plugin liest die Namen nie, es schreibt sie
            // nur - einmal je Beitritt, auf den Hauptschluessel. Der Leser ist die
            // Spielerseite [Schritt 17].
            namensablage = new MariaSpielernamen(datenbank);
            // KEIN Zwischenspeicher: Geschrieben wird je /verknuepfen, gelesen von der
            // Spielerseite. Das Ersetzen ist eine Transaktion (MariaVerknuepfungen).
            verknuepfablage = new MariaVerknuepfungen(datenbank);
            // KEIN Zwischenspeicher: Der Beleg ist der Riegel gegen doppeltes Gold, und
            // das Einloesen ist ein UPDATE mit Zeilenzahl - beides gehoert an die
            // Datenbank und an keinen gemerkten Stand [Plan 12b.7].
            freischaltablage = new MariaFreischaltungen(datenbank);
            // KEIN Zwischenspeicher: Der Doppelkauf prallt am Primaerschluessel ab und
            // das Anlegen ohne Besitz am Fremdschluessel - beides gehoert an die
            // Datenbank. Gelesen wird beim Beitritt, beim Kauf und je Takt fuer die
            // Karte [Plan 15 Zeile 18a].
            kosmetikablage = new MariaKosmetik(datenbank);
            // KEIN Zwischenspeicher: eine Abfrage auf den Hauptschluessel, und nur
            // solange der Spieler in einem Stationsbereich steht.
            rundgangsablage = new MariaRundgang(datenbank);
            // KEIN Zwischenspeicher, wie beim Rundgang: Der Eintrag ist der Riegel gegen
            // die zweite Belohnung, und er gehoert in denselben Zug wie die Buchung.
            fundablage = new MariaFunde(datenbank);
            // Die Rennen [05.12.2026]: KEIN Zwischenspeicher, wie bei den Funden - die
            // Marken sind Riegel und gehoeren in denselben Zug wie die Buchung.
            rennablage = new MariaRennen(datenbank);
            // Die Schnitzeljagd [06.12.2026]: KEIN Zwischenspeicher - Stempel und Marken
            // sind Riegel und gehoeren in denselben Zug wie die Buchung.
            jagdablage = new MariaJagd(datenbank);
            // Die Grundsteuer [06.12.2026]: KEIN Zwischenspeicher - der Wochenriegel gehoert
            // in denselben Zug wie die Buchung.
            steuerablage = new de.freimarken.daten.MariaSteuer(datenbank);
            // Die Bankfaecher [07.12.2026, C3]: KEIN Zwischenspeicher - jede Aenderung ist
            // bedingt und gehoert in denselben Zug wie die Buchung dahinter.
            bankfachablage = new de.freimarken.daten.MariaBankfaecher(datenbank);
            // Die Marktwerbung [07.12.2026, C4]: KEIN Zwischenspeicher - jede Aenderung ist
            // bedingt und gehoert in denselben Zug wie die Buchung dahinter.
            werbeablage = new de.freimarken.daten.MariaWerbung(datenbank);
            // Heimatpunkte [07.12.2026]: KEIN Zwischenspeicher - der Platzzaehler ist ein
            // Riegel und gehoert in denselben Zug wie die Abbuchung.
            heimatablage = new de.freimarken.daten.MariaHeimat(datenbank);
            // Verzierungsmuster [07.12.2026]: KEIN Zwischenspeicher - die Zeile ist der
            // Riegel gegen den Doppelkauf und gehoert in denselben Zug wie die Abbuchung.
            verzierungsablage = new de.freimarken.daten.MariaVerzierungen(datenbank);
            // Bundesprojekte [07.12.2026]: KEIN Zwischenspeicher - jeder Zustandswechsel ist
            // ein Riegel und gehoert in denselben Zug wie die Buchung.
            bundesprojektablage = new de.freimarken.daten.MariaBundesprojekte(datenbank);
            // Die Ausbaustufen [C1]: Der Zwischenspeicher steht im Stadtausbau, die
            // Stufe selbst ist ein Riegel und gehoert in den Zug der Abbuchung.
            ausbauablage = new de.freimarken.daten.MariaAusbau(datenbank);
            // VOLLSTAENDIG und ohne Verfall, wie die Grundstuecke - und mit einer
            // Obergrenze aus der Weltgeometrie: hoechstens 1443 Inseln. Die Rechnung
            // steht an ZwischenspeicherWolken. Gefuellt wird in richteWolkenEin.
            wolkenstaende = new ZwischenspeicherWolken(new MariaWolken(datenbank));
            datenbankzug.leertAuch(wolkenstaende::leeren);
            getLogger().info("Datenbank bereit: " + ohneGeheimnis(url));
            return true;
        } catch (SQLException | RuntimeException fehler) {
            getLogger().severe("Die Datenbank ist eingetragen, antwortet aber nicht: "
                    + fehler.getMessage());
            getLogger().severe("Freimarken startet nicht. Lieber kein Server als einer, der "
                    + "Parzellen vergibt und beim Neustart vergisst.");
            if (datenbank != null) {
                datenbank.close();
                datenbank = null;
            }
            return false;
        }
    }

    /**
     * Die Adresse ohne alles hinter dem Fragezeichen.
     *
     * <p>Dort koennen Benutzer und Passwort stehen, und das Protokoll liest spaeter jemand,
     * der es nicht lesen soll.
     */
    private static String ohneGeheimnis(String url) {
        int fragezeichen = url.indexOf('?');
        return fragezeichen < 0 ? url : url.substring(0, fragezeichen);
    }

    /**
     * Der Generator gilt auch, wenn die Welt ueber die bukkit.yml geladen wird.
     *
     * <p>Zweiter Riegel gegen denselben Unfall: Wer die Welt dort eintraegt, bekommt
     * trotzdem das Raster und nicht Vanille-Gelaende.
     */
    @Override
    public ChunkGenerator getDefaultWorldGenerator(String weltName, String kennung) {
        // Nur fuer die Markstadt. Frueher gab diese Methode das Raster fuer JEDEN Namen
        // zurueck - solange es eine einzige Welt gab, fiel das nicht auf. Seit es mehrere
        // gibt, haette eine Welt, die dieses Plugin in der bukkit.yml als Generator nennt,
        // Parzellenmauern statt Gelaende bekommen.
        return gehoertZurMarkstadt(weltName) ? generator : null;
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(String weltName, String kennung) {
        return gehoertZurMarkstadt(weltName) ? generator.getDefaultBiomeProvider(null) : null;
    }

    /**
     * Ob dieser Weltname die Markstadt meint.
     *
     * <p>Mit {@code endsWith} und nicht mit {@code equals}: Bukkit reicht hier je nach Weg
     * den blossen Namen oder den Ordnerpfad herein, und seit Paper 26.1 liegt eine zur
     * Laufzeit erzeugte Welt unter {@code dimensions/freimarken/markstadt}.
     */
    private static boolean gehoertZurMarkstadt(String weltName) {
        if (weltName == null) {
            return false;
        }
        String klein = weltName.toLowerCase(java.util.Locale.ROOT);
        // Kein blosses endsWith: Eine Welt namens "nebenmarkstadt" bekaeme sonst das
        // Parzellenraster - und zwar ueber die bukkit.yml, an Weltenliste vorbei. Also
        // entweder genau der Name oder der letzte Teil eines Pfades.
        return klein.equals(MARKSTADT) || klein.endsWith("/" + MARKSTADT)
                || klein.endsWith("\\" + MARKSTADT);
    }

    /**
     * Baut den Befehlsbaum von {@code /beruf} - im Ereignis, nicht im onEnable.
     *
     * <p>Anders als {@link #bundBefehle} mit einem Feld [J1-Rest]: Das Meisterbuch braucht
     * DASSELBE Exemplar wie der Befehl, denn es merkt das Angebot, das der Befehl einloest.
     * Angemeldet wird der Baum trotzdem nur einmal, im Ereignis.
     */
    private BerufeBefehle berufeBefehle() {
        // EIN Exemplar fuer Befehl UND Meisterbuch [J1-Rest]: Das Menue merkt das Angebot,
        // und das Ja tippt den Befehl - zwei Exemplare haetten zwei Merklisten, und das Ja
        // faende nie ein Angebot.
        if (berufsbefehle == null) {
            berufsbefehle = new BerufeBefehle(berufsablage, berufe, wirtschaft, kasse, uhr,
                    getLogger(), sprache, zug, berufsstufenbuch);
            berufsbefehle.setzeFaehigkeiten(faehigkeiten);
            berufsbefehle.setzeKaufort(kaufort);
            berufsbefehle.setzeFertigkeitswache(fertigkeitswache);
        }
        return berufsbefehle;
    }

    /**
     * Das Lesepult und der Aushang im Zunfthaus [J1-Rest] - Orte aus der Welt, NUR beim
     * Start gelesen. Das Pult oeffnet das Menue der Figur mit {@code menue: meisterbuch};
     * ohne Figur die Zeilen von {@code /beruf stufe}.
     */
    private void richteMeisterbuchEin() {
        Meisterbuchpult.Orte orte = Meisterbuchpult.ausKonfiguration(getConfig());
        orte.klagen().forEach(getLogger()::severe);
        org.bukkit.World welt = eigeneWelt(orte.welt());
        Meisterbuchpult meisterbuchpult = new Meisterbuchpult(welt, orte.pult().orElse(null),
                wer -> {
                    Figurenliste.Figur figur = ortsfiguren == null ? null
                            : ortsfiguren.figuren().stream()
                                    .filter(f -> "meisterbuch".equals(f.menue()))
                                    .findFirst().orElse(null);
                    if (figur != null && ortsmenues != null) {
                        ortsmenues.oeffne(wer, figur);
                    } else {
                        wer.performCommand("beruf " + BerufeBefehle.STUFE);
                    }
                });
        // Kaufen nur beim Zunftmeister [J2-Nachzug]: Orte LIVE aus den Figuren mit
        // menue: meisterbuch und dem Pult (es oeffnet das Figurmenue aus der Ferne - fehlte
        // es hier, scheiterte dessen Ja). Keine kopierten Koordinaten.
        {
            int radius = orte.kaufRadius();
            kaufort = wer -> {
                Player p = getServer().getPlayer(wer);
                if (p == null) {
                    return false;
                }
                List<Meisterbuchpult.Kaufort> k = new ArrayList<>();
                if (ortsfiguren != null) {
                    ortsfiguren.figuren().stream()
                            .filter(f -> "meisterbuch".equals(f.menue()))
                            .forEach(f -> k.add(new Meisterbuchpult.Kaufort(f.welt(), f.x(),
                                    f.y(), f.z())));
                }
                orte.pult().ifPresent(pult -> k.add(new Meisterbuchpult.Kaufort(orte.welt(),
                        pult.x(), pult.y(), pult.z())));
                org.bukkit.Location wo = p.getLocation();
                return Meisterbuchpult.inReichweite(k, weltnameZu(p.getWorld()), wo.getX(),
                        wo.getY(), wo.getZ(), radius);
            };
            if (berufsbefehle != null) {
                berufsbefehle.setzeKaufort(kaufort);
            }
            getLogger().info("Berufsstufen: Meisterbriefe nur im Umkreis von " + radius
                    + " Bloecken um den Zunftmeister (Figur menue: meisterbuch) und das"
                    + " Meisterbuch-Pult; ohne beide ueberall.");
        }
        if (meisterbuchpult.hatPult()) {
            getServer().getPluginManager().registerEvents(meisterbuchpult, this);
        } else if (orte.pult().isPresent()) {
            getLogger().severe("Berufsstufen: Meisterbuch eingetragen, aber die Welt "
                    + orte.welt() + " ist nicht geladen - kein Lesepult.");
        }
        meisteraushang = new Meisteraushang(welt, orte.aushang().orElse(null), sprache,
                () -> wirtschaft.werte().berufsstufen());
        if (meisteraushang.hatTafel()) {
            getServer().getPluginManager().registerEvents(meisteraushang, this);
            meisteraushang.stelle();
        }
    }

    /**
     * Die Startpruefung der Stufennamen und Faehigkeiten [J1-Rest]: NENNT jede fehlende Zeile,
     * schaltet aber nichts ab - der Stufenname faellt auf die config.yml zurueck, eine
     * Faehigkeit bleibt im Meisterbuch weg.
     */
    private void nenneStufenOhneWort() {
        var saetze = sprachstand.buch().saetze();
        List<String> fehlen = new ArrayList<>();
        for (de.freimarken.kern.Berufsstufenwerte.Stufe s
                : wirtschaft.werte().berufsstufen().stufen()) {
            if (s.nummer() < 1 || s.nummer() > 9) {
                continue;
            }
            if (!saetze.containsKey(new Stufenname(s.nummer()).pfad())) {
                fehlen.add(new Stufenname(s.nummer()).pfad());
            }
            for (String beruf : berufe.berufe()) {
                if (berufe.istGrundberuf(beruf)
                        && !saetze.containsKey(new Faehigkeitssatz(beruf, s.nummer()).pfad())) {
                    fehlen.add(new Faehigkeitssatz(beruf, s.nummer()).pfad());
                }
            }
        }
        if (!fehlen.isEmpty()) {
            getLogger().warning("Berufsstufen: in der Sprachdatei fehlen " + fehlen.size()
                    + " Zeilen (Stufenname faellt auf die config.yml zurueck, die Faehigkeit"
                    + " fehlt im Meisterbuch): " + String.join(", ", fehlen));
        }
    }



    /**
     * Baut den Befehlsbaum von {@code /regeln} - im Ereignis, nicht im onEnable.
     *
     * <p>Dieselbe Form und derselbe Grund wie bei {@link #menueBefehle}. Die HAND steht
     * hier und nicht im Befehl: Die Dialog-API von Paper laeuft in keiner Probe, und was
     * nicht laeuft, gehoert hinter eine Naht. Der LOGGER geht mit hinein, weil die Hand
     * das einzige Stueck des Plugins ist, dessen Scheitern niemand sonst bemerkt - ein
     * Spieler sieht dann nur Chatzeilen statt eines Fensters.
     */
    private RegelnBefehle regelnBefehle() {
        Formularhand hand = new Formularhand(getLogger());
        // DIESELBE Hand fuer beide Fenster: Das Lesefenster hat einen Knopf, das
        // Anmeldeformular zwei. Zwei Haende meldeten denselben Ausfall zweimal, denn
        // jede haette ihren eigenen Zaehler.
        return new RegelnBefehle(hand::zeige, sprache, anmeldung,
                new Anmeldeformular(hand::frage, sprache));
    }

    /**
     * Baut den Befehlsbaum von {@code /menu} - im Ereignis, nicht im onEnable.
     *
     * <p>Dieselbe Form und derselbe Grund wie bei {@link #berufeBefehle}. Die HAND steht
     * hier und nicht im Befehl: {@code Bukkit.createInventory} und {@code new ItemStack}
     * brauchen einen laufenden Server, und hinter der Naht laeuft jeder Zweig des Befehls
     * durch eine Probe.
     */
    private MenueBefehle menueBefehle() {
        Menuehand hand = new Menuehand(sprache, getLogger());
        return new MenueBefehle(hand::oeffne, sprache);
    }

    /**
     * Baut den Befehlsbaum von {@code /rang} - im Ereignis, nicht im onEnable.
     *
     * <p>Dieselbe Form und derselbe Grund wie bei {@link #berufeBefehle}. Die MESSUNG ist
     * woertlich dieselbe Naht wie beim Muenzhaus: ein Lambda auf das Feld
     * {@code aufstiegslauf}, denn der entsteht erst in {@code richteRaengeEin} und ist
     * die EINE Stelle, die eine Bedingung messen darf. Ist das Feld null - der Start ist
     * vorher abgebrochen -, gilt KEIN Messwert; dann zeigt die Auskunft jede Bedingung
     * als offen, und das ist die sichere Richtung: Lieber zeigt sie zu wenig, als dass
     * sie einen Aufstieg verspricht, den der Aufstiegslauf nicht gibt.
     */
    private RangBefehle rangBefehle() {
        return new RangBefehle(new Rangschau(rangablage, wirtschaft,
                (wer, gebraucht) -> aufstiegslauf == null
                        ? java.util.Map.of()
                        : aufstiegslauf.messeFuer(wer, gebraucht)),
                sprache, getLogger());
    }

    /**
     * Die Grundsteuer [06.12.2026, B1]: Buch und Wochentakt. Der Takt fragt jede Minute;
     * erhoben wird nur beim ersten Schlag einer neuen Woche (der Wochenriegel steht in der
     * Ablage), also kostet ein Schlag sonst eine einzige Abfrage.
     */
    private void richteSteuerEin() {
        steuerbuch = new de.freimarken.kern.Steuerbuch(steuerablage,
                () -> wirtschaft.werte().grundsteuer(), kasse, stadtkasse,
                this::steuerbestand, this::belegteZellen, zug,
                () -> wirtschaft.werte().zeit().zone(), uhr);
        // DIE NEUKAUFSPERRE: jedem Buch mit einem Kaufweg die echte Sperre. Ohne diese
        // Zeilen bliebe die Vorgabe "nie gesperrt" stehen - Schuld liefe auf und sperrte
        // nichts. Die Tafel in SteuersperreTafelTest haelt jede Zeile.
        buch.gibSteuersperre(steuerbuch);
        if (inselbuch != null) {
            inselbuch.gibSteuersperre(steuerbuch);
        }
        if (wolkenbuch != null) {
            wolkenbuch.gibSteuersperre(steuerbuch);
        }
        if (freistadtbuch != null) {
            freistadtbuch.gibSteuersperre(steuerbuch);
        }
        if (grundstuecksbuch != null) {
            grundstuecksbuch.gibSteuersperre(steuerbuch);
        }
        Steuerwache steuerwache = new Steuerwache(steuerbuch, sprache, getLogger());
        // Beitritt mit Schuld UND laufender Miete [08.12.2026, F5]: dazu der Mietsatz. Nur
        // lesend, gefragt beim Beitritt - Bankfach und Laden stehen dann laengst. Das Haus
        // [Merge 4]: ein beendeter Vertrag ist geloescht, also zaehlt jede Zeile.
        // Die Frage selbst steht in mietetLaufend [09.12.2026, F7] - dort ohne Server pruefbar.
        steuerwache.gibMietfrage(wer -> mietetLaufend(wer, bankfachBefehle, mietbuch, hausbuch));
        getServer().getPluginManager().registerEvents(steuerwache, this);
        steuerBefehle = new SteuerBefehle(steuerbuch, sprache, getLogger());
        getServer().getScheduler().runTaskTimer(this, this::steuerTakt, 1_200L, 1_200L);
        getLogger().info("Grundsteuer: " + wirtschaft.werte().grundsteuer()
                + " - erhoben wird zum Wochenwechsel (Montag).");
    }

    /**
     * Die Mietfrage der Steuerwache [09.12.2026, F7, vorher Lambda]: laeuft fuer den Spieler
     * eine Miete - ein Bankfach, ein Laden oder ein Haus? Ein gekuendigter Hausvertrag
     * laeuft bis zum Ende der bezahlten Woche und zaehlt, ein beendeter ist geloescht.
     * Jedes Buch darf {@code null} sein (nicht gebaut) - dann zaehlt es nicht.
     */
    static boolean mietetLaufend(java.util.UUID wer, BankfachBefehle bankfach, Mietbuch laeden,
                                 de.freimarken.kern.Hausbuch haeuser) {
        return (bankfach != null && !bankfach.buch().faecher(wer).isEmpty())
                || (laeden != null && laeden.vertragVon(wer) != null)
                || (haeuser != null && !haeuser.vertraege(wer).isEmpty());
    }

    /** Ein Schlag des Steuertakts - eine Stoerung landet im Protokoll, nie im Takt. */
    private void steuerTakt() {
        try {
            var abschluss = steuerbuch.schliesseWochen(uhr.instant());
            if (abschluss.konten() > 0) {
                getLogger().info("Grundsteuer: " + abschluss.konten() + " Konten, erhoben "
                        + abschluss.erhoben() + ", offene Schuld " + abschluss.neueSchuld()
                        + ".");
            }
            abschluss.stoerungen().forEach(fehler -> getLogger().log(
                    java.util.logging.Level.SEVERE, "Grundsteuer: ein Konto nicht erhoben ("
                            + fehler.getClass().getSimpleName() + ")", fehler));
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.SEVERE, "Grundsteuer: Wochenlauf"
                    + " gestoert (" + fehler.getClass().getSimpleName() + ")", fehler);
        }
    }

    /** Was die Grundsteuer zaehlt: Parzellen, Meerinseln, Wolken und Freistaedte. */
    private List<de.freimarken.kern.Parzelle> steuerbestand() {
        List<de.freimarken.kern.Parzelle> alles = new ArrayList<>();
        if (markstadt != null) {
            alles.addAll(lager.besitzIn(markstadt.key().asString(),
                    de.freimarken.kern.Art.PARZELLE));
        }
        alles.addAll(lager.besitzIn(weltschluessel(inselwelt), de.freimarken.kern.Art.WERDER));
        alles.addAll(lager.besitzIn(weltschluessel(wolkenwelt), de.freimarken.kern.Art.WOLKE));
        alles.addAll(lager.besitzIn(weltschluessel(freistadtwelt),
                de.freimarken.kern.Art.FREISTADT));
        return alles;
    }

    /** Die belegten Zellen einer Freistadt: die Flaeche ihrer vergebenen Grundstuecke. */
    private int belegteZellen(de.freimarken.kern.Parzelle stadt) {
        if (grundstuecksablage == null) {
            return 0;
        }
        return grundstuecksablage.inStadt(stadt.id()).stream()
                .mapToInt(g -> g.flaeche().zellen()).sum();
    }

    /**
     * DIE SCHNITZELJAGD [06.12.2026]: das Buch, die Wache (Startschild und Stempel), der Takt
     * des Wochenabschlusses, der Aushang und der Befehl.
     *
     * <p>Buch, Takt und Befehl stehen IMMER - {@code /jagd} antwortet auch ohne Station, und
     * der Wochenabschluss zahlt auch dann. Die Wache hoert nur zu, wenn es Stationen gibt.
     * Der Zufall der Ziehung ist ein {@link SecureRandom}: Das Repo ist oeffentlich, und eine
     * vorhersagbare Ziehung waere eine Liste der Stationen.
     *
     * <p>OHNE DIESE ZEILEN stempelt niemand: Die Stationen stuenden im Plan, und kein Klick
     * kaeme beim Jagdbuch an.
     */
    private void richteJagdEin() {
        Jagdbuch jagdbuch = new Jagdbuch(jagdablage, jagdliste.plan(), jagdliste.werte(), kasse,
                kosmetikablage, () -> wirtschaft.werte().muenzhaus().kosmetik(), zug,
                () -> wirtschaft.werte().zeit().zone(), uhr, new SecureRandom());
        org.bukkit.World jagdwelt = eigeneWelt(jagdliste.welt());
        jagdwache = new Jagdwache(jagdbuch, jagdwelt,
                jagdliste.startknopf().orElse(null), sprache, Jagdwache::spieleEffekt, uhr,
                getServer()::getOnlinePlayers, wer -> getServer().getPlayer(wer),
                Spielername::von, getLogger());
        // Konfetti am Ende der Jagd [A33] - dieselbe Stelle wie im Rennziel; [A34, Pruefer 33]
        // NUR fuer den Spieler, sonst verriete es Umstehenden die letzte Station.
        jagdwache.gibGeschafftHaken(wer -> wirfKonfetti(wer, true));
        if (jagdwache.hatStationen()) {
            getServer().getPluginManager().registerEvents(jagdwache, this);
        } else if (!jagdliste.plan().leer() && jagdliste.werte().an()) {
            getLogger().severe("Schnitzeljagd: " + jagdliste.plan().anzahl() + " Stationen"
                    + " eingetragen, aber die Welt \"" + jagdliste.welt() + "\" ist nicht"
                    + " geladen - keine ist zu stempeln.");
        }
        // Der Takt des Wochenabschlusses - jede Minute, unabhaengig vom Aushang. Er fragt die
        // Ablage nur einmal je Woche, danach merkt er sich die abgeschlossene Woche.
        getServer().getScheduler().runTaskTimer(this, jagdwache::imTakt, 1_200L, 1_200L);
        // Eine Station der gespeicherten Ziehung, die im Plan fehlt, liesse das Jagdbuch stumm
        // weg - und mitten im Lauf verrutschte die Reihenfolge.
        if (jagdbuch.aktiv()) {
            try {
                jagdablage.ziehung(jagdbuch.wocheVon(uhr.instant())).flatMap(namen ->
                        Jagdliste.fehltInZiehung(namen, jagdliste.plan()))
                        .ifPresent(getLogger()::severe);
            } catch (RuntimeException fehler) {
                getLogger().warning("Schnitzeljagd: Die Ziehung dieser Woche war beim Start"
                        + " nicht lesbar (" + fehler.getClass().getSimpleName() + ").");
            }
        }
        jagdaushang = new Jagdaushang(jagdwelt, jagdbuch, jagdliste.aushang().orElse(null),
                sprache, Spielername::von, getLogger(), uhr);
        if (jagdaushang.hatTafel()) {
            getServer().getPluginManager().registerEvents(jagdaushang, this);
            jagdaushang.stelle();
            getServer().getScheduler().runTaskTimer(this, jagdaushang::schlag, 1_200L, 1_200L);
        }
        // Die Namenssuche findet auch einen lange Abwesenden, wie bei /funde.
        jagdBefehle = new JagdBefehle(jagdbuch, sprache, Spielername::kennungAuchAbwesend,
                Spielername::von, getLogger());
    }

    /**
     * DIE BUNDESPROJEKTE [07.12.2026, B2]: das Buch, die Tafel der Spendenhalle, die Befehle
     * und die Meldung erstatteter Spenden beim Beitritt.
     *
     * <p>Buch und Befehle stehen IMMER - {@code /spenden} geht auch ohne Halle. Die Tafel
     * steht nur, wenn die Bauseite einen Aushang eingetragen hat und die Welt geladen ist.
     *
     * <p>OHNE DIESE ZEILEN spendet niemand, und eine Erstattung an einen Abwesenden erreicht
     * ihn nie.
     */
    private void richteSpendenhalleEin() {
        de.freimarken.kern.Bundesprojektbuch spendenbuch =
                new de.freimarken.kern.Bundesprojektbuch(bundesprojektablage,
                        bundesprojektliste::werte, kasse, kosmetikablage,
                        () -> wirtschaft.werte().muenzhaus().kosmetik(), zug);
        org.bukkit.World spendenwelt = eigeneWelt(bundesprojektliste.welt());
        spendenaushang = new Spendenaushang(spendenwelt, spendenbuch,
                bundesprojektliste.aushang().orElse(null), sprache, Spielername::von,
                getLogger(), uhr);
        if (spendenaushang.hatTafel()) {
            getServer().getPluginManager().registerEvents(spendenaushang, this);
            spendenaushang.stelle();
            getServer().getScheduler().runTaskTimer(this, spendenaushang::schlag, 1_200L,
                    1_200L);
        } else if (bundesprojektliste.aushang().isPresent()) {
            getLogger().severe("Bundesprojekte: Aushang eingetragen, aber die Welt "
                    + bundesprojektliste.welt() + " ist nicht geladen - keine Tafel.");
        }
        // Spendenstock (Klick) und Bossbar [B2 F1/F2]. Die Klickzeilen holt sie bei
        // /spenden - darum ueber das Feld, das gleich darunter gesetzt wird.
        Spendenhalle halle = new Spendenhalle(spendenwelt,
                bundesprojektliste.spendenstock().orElse(null),
                bundesprojektliste.bossbarRadius(), spendenbuch, sprache,
                wer -> spendenBefehle.zeigeStock(wer, bundesprojektliste.knoepfe()),
                getServer()::getPlayer, getLogger(), uhr);
        spendenhalle = halle;
        if (halle.hatStock()) {
            getServer().getPluginManager().registerEvents(spendenhalle, this);
            if (halle.hatBalken()) {
                halle.erneuere();
                getServer().getScheduler().runTaskTimer(this, halle::takt, Spendenhalle.TAKT,
                        Spendenhalle.TAKT);
            }
        } else if (bundesprojektliste.spendenstock().isPresent()) {
            getLogger().severe("Bundesprojekte: Spendenstock eingetragen, aber die Welt "
                    + bundesprojektliste.welt() + " ist nicht geladen - kein Klick, keine"
                    + " Bossbar.");
        }
        Spendenaushang tafel = spendenaushang;
        spendenBefehle = new SpendenBefehle(spendenbuch, sprache,
                getServer()::getOnlinePlayers, Spielername::von, () -> {
                    tafel.erneuere();
                    halle.erneuere();
                }, getLogger(), uhr);
        getServer().getPluginManager().registerEvents(spendenBefehle, this);
    }

    /** Startschild und Stempel der Jagd - auch der Jagdmeister startet ueber sie [O2]. */
    private Jagdwache jagdwache;

    /** Die Dorfbewohner an den Orten [07.12.2026, O1] - gebaut in richteFigurenEin. */
    private Ortsfiguren ortsfiguren;
    /** Die Bukkit-Haelfte der Ortsmenues - auch der Seitenwechsel der Menuewache. */
    private Ortsmenues ortsmenues;
    /** Die Klaenge der Ortsmenues - beim Start und bei figuren neu gelesen. */
    private volatile Figurenliste.Klaenge figurenklaenge = Figurenliste.Klaenge.vorgabe();

    /**
     * DIE BANKFAECHER [07.12.2026, C3]: {@code /bankfach}, die Wache beim Beitritt und der
     * Tagestakt der Wochenmiete. {@code bankfach:} NUR BEIM START gelesen. VOR den Figuren:
     * Der Kaemmerer bekommt die Befehle. Ohne diese Zeilen bucht niemand eine Miete.
     */
    private void richteBankfachEin() {
        Bankfachliste.Ergebnis liste = Bankfachliste.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        de.freimarken.kern.Bankfachwerte werte = liste.werte();
        de.freimarken.kern.Bankfachbuch bankfachbuch = new de.freimarken.kern.Bankfachbuch(
                bankfachablage, abholablage, kasse, zug, () -> werte, uhr::instant,
                () -> wirtschaft.werte().zeit().zone());
        bankfachBefehle = new BankfachBefehle(bankfachbuch, sprache, getLogger());
        bankfachBefehle.gibAbholbuch(abholbuch);
        bankfachbuch.gibSteuersperre(steuerweiche);
        getServer().getPluginManager().registerEvents(bankfachBefehle, this);
        // Das Fenster [J5]: Sperre, Raeumung und Kuendigung schliessen es VORHER (Riegel).
        bankfachfenster = new Bankfachfenster(bankfachbuch, sprache,
                (ticks, was) -> getServer().getScheduler().runTaskLater(this, was, ticks)::cancel,
                getLogger());
        bankfachbuch.setzeRiegel(bankfachfenster);
        getServer().getPluginManager().registerEvents(bankfachfenster, this);
        // Die Reichweite im Takt [Gutachten J5]: Mitfahrer loesen kein PlayerMoveEvent aus.
        getServer().getScheduler().runTaskTimer(this, bankfachfenster::pruefeReichweite,
                20L, 20L);
        getServer().getScheduler().runTaskTimer(this,
                () -> bankfachBefehle.takt(getServer()::getPlayer), 1_200L, 1_200L);
    }

    /**
     * DIE MARKTWERBUNG [07.12.2026, C4]: das Buch auf den Wirtschaftswerten (werbung: wird
     * beim Neuladen uebernommen) und der Ablauf-Lauf, stuendlich: Er loescht Zeilen 30 Tage
     * nach ihrem Ende. Menue, /markt-Block und Aushang haengen sich im naechsten Schritt an.
     */
    private void richteWerbungEin() {
        werbebuch = new de.freimarken.kern.Werbebuch(werbeablage, kasse, zug,
                () -> wirtschaft.werte().marktwerbung(), uhr::instant);
        werbebuch.gibSteuersperre(steuerweiche);
        de.freimarken.kern.Werbebuch buch = werbebuch;
        getServer().getScheduler().runTaskTimer(this, () -> {
            try {
                int weg = buch.raeumeAb();
                if (weg > 0) {
                    getLogger().info("Werbung: " + weg + " abgelaufene Zeilen geloescht.");
                }
            } catch (RuntimeException fehler) {
                getLogger().warning("Werbung: Ablauf-Lauf gescheitert ("
                        + fehler.getClass().getSimpleName() + ") - der naechste versucht es"
                        + " wieder.");
            }
        }, 1_200L, 72_000L);
        werbungBefehle = new WerbungBefehle(buch, shopablage, sprache,
                () -> wirtschaft.werte().zeit().zone(), Spielername::von, getLogger());
        // Stumm haengt nichts aus [08.12.2026, F3] - die Strafwache wird beim Aufruf gelesen.
        werbungBefehle.gibStummfrage(wer -> strafwache == null ? List.of()
                : strafwache.absageFuerChat(wer, Spielername.von(wer)));
        werbungBefehle.eckstandAus(() -> wirtschaft.werte().laeden().eckMiete());
        // Der Aushang im Kontor: Ort von der Bauseite (werbung.aushang.welt/ort).
        List<String> klagen = new ArrayList<>();
        Werbeliste.Aushang ort = Werbeliste.aushang(getConfig(), klagen).orElse(null);
        klagen.forEach(k -> getLogger().severe("Werbung: " + k));
        werbeaushang = new Werbeaushang(ort == null ? null : eigeneWelt(ort.welt()), buch,
                ort == null ? null : ort.ort(), sprache, Spielername::von, getLogger(), uhr);
        if (werbeaushang.hatTafel()) {
            getServer().getPluginManager().registerEvents(werbeaushang, this);
            werbeaushang.erneuere();
            getServer().getScheduler().runTaskTimer(this, werbeaushang::schlag, 1_200L,
                    1_200L);
            werbungBefehle.nachAushang(werbeaushang::erneuere);
        } else if (ort != null) {
            getLogger().severe("Werbung: Aushang eingetragen, aber die Welt " + ort.welt()
                    + " ist nicht geladen - keine Tafel.");
        }
    }

    /**
     * DIE FIGUREN [07.12.2026, O1]: benannte Dorfbewohner aus {@code figuren:}, ihr Klick
     * oeffnet das Ortsmenue. NACH dem Schmied: Er bekommt die Schmied-Figuren fuer Radius
     * und Gruppen. VOR der Menuewache: Sie bekommt den Seitenwechsel.
     */
    private void richteFigurenEin() {
        Spaeter spaeter = (ticks, was) ->
                getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
        ortsmenues = new Ortsmenues(new Menuehand(sprache, getLogger()), schmiedBefehle,
                id -> ortsfiguren == null ? null : ortsfiguren.figur(id),
                () -> figurenklaenge, sprache, spaeter,
                new Dialogeingabe(sprache, spaeter, getLogger()).mitSperre(this::adresssperre),
                // Die anderen Orte [O2]: Spendenverwalter, Jagdmeister, Rennleiter,
                // Stadtfuehrerin. Fehlt einer, sagt seine Figur "kommt bald".
                new Ortsmenues.Orte(spendenBefehle, () -> bundesprojektliste.knoepfe(),
                        jagdwache, rennBefehle, rundgangBefehle != null, getLogger(),
                        bankfachBefehle, bankfachfenster, werbungBefehle,
                        // Das Meisterbuch [J1-Rest]: DASSELBE Exemplar wie /beruf.
                        berufsstufenbuch == null ? null : berufeBefehle()),
                // Die Welt des Kaemmerers [Gutachten last]: ueber den Schluessel.
                this::eigeneWelt);
        nenneStufenOhneWort();
        richteMeisterbuchEin();
        ortsfiguren = new Ortsfiguren(this::eigeneWelt, ortsmenues::oeffne, getLogger());
        getServer().getPluginManager().registerEvents(ortsfiguren, this);
        lieseFiguren(getConfig());
    }

    /** Was {@link #lieseFiguren} meldet: Klagen beim Lesen und sofort gestellte Figuren. */
    private record Figurenlauf(int klagen, int gestellt) {
    }

    /** Liest figuren:, Klaenge und Schmied-Gruppen und stellt alle Figuren neu. */
    private Figurenlauf lieseFiguren(org.bukkit.configuration.ConfigurationSection datei) {
        Figurenliste.Ergebnis liste = Figurenliste.ausKonfiguration(datei);
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        figurenklaenge = liste.klaenge();
        List<String> artklagen = new ArrayList<>();
        Schmiedarten arten = Schmiedarten.ausKonfiguration(datei, artklagen);
        artklagen.forEach(getLogger()::severe);
        if (schmiedBefehle != null) {
            schmiedBefehle.setzeFiguren(ortsfiguren::figuren, arten, this::eigeneWelt);
        }
        int gestellt = ortsfiguren.stelleNeu(liste.figuren());
        // Die Klammer nur, wenn wirklich welche fehlen [08.12.2026, F5, Startlauf Befund 4].
        getLogger().info("Figuren: " + gestellt + " von " + liste.figuren().size()
                + " gestellt" + (gestellt < liste.figuren().size()
                ? " (die anderen beim Laden ihres Chunks)." : "."));
        return new Figurenlauf(liste.klagen().size() + artklagen.size(), gestellt);
    }

    /** {@code /freimarken figuren neu}: frisch aus der Datei lesen und neu stellen. */
    private void stelleFigurenNeu(Audience empfaenger, String wer) {
        if (ortsfiguren == null) {
            return;
        }
        org.bukkit.configuration.file.YamlConfiguration datei =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File(getDataFolder(), "config.yml"));
        Figurenlauf lauf = lieseFiguren(datei);
        // Die GESTELLTE Zahl [08.12.2026, Probeserver]: Der Satz sagt "neu gestellt", und
        // die Figuren ungeladener Chunks stehen erst beim Laden - die gelesene Zahl war 36,
        // gestellt waren 0. Die gelesene steht im Serverprotokoll.
        sprache.sende(empfaenger, MenueSatz.FIGUREN_NEU, Einsatz.von("anzahl",
                lauf.gestellt()).mit("klagen", lauf.klagen()));
    }

    /**
     * DER SCHMIED [07.12.2026, C2]: Theke (Klick), {@code /schmied} und die Preistafel.
     * NUR BEIM START gelesen. {@code /schmied} steht IMMER - ohne Theke sagt er es.
     *
     * <p>OHNE DIESE ZEILEN repariert niemand: Die Werkstatt-Sperren nehmen jeden anderen Weg.
     */
    private void richteSchmiedEin() {
        Schmiedeliste.Ergebnis liste = Schmiedeliste.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        org.bukkit.World schmiedwelt = eigeneWelt(liste.welt());
        de.freimarken.kern.Schmiedebuch schmiedebuch =
                new de.freimarken.kern.Schmiedebuch(kasse, liste::werte);
        // Die Verzierungen [07.12.2026, E4]: DIESELBE Kasse, Goldkasse und derselbe Zug wie
        // ueberall - Mark-Muster buchen SCHMIED_MUSTER, Goldmark-Muster MUENZHAUS_KAUF.
        de.freimarken.kern.Verzierungsbuch verzierungsbuch =
                new de.freimarken.kern.Verzierungsbuch(verzierungsablage, kasse, goldkasse, zug,
                        liste::verzierung, uhr::instant);
        // Die Gravur [07.12.2026, E5]: DIESELBE Kasse, Grund SCHMIED_GRAVUR.
        de.freimarken.kern.Gravurbuch gravurbuch =
                new de.freimarken.kern.Gravurbuch(kasse, liste::gravur);
        schmiedebuch.gibSteuersperre(steuerweiche);
        verzierungsbuch.gibSteuersperre(steuerweiche);
        gravurbuch.gibSteuersperre(steuerweiche);
        schmiedBefehle = new SchmiedBefehle(schmiedebuch, verzierungsbuch, gravurbuch,
                schmiedwelt, liste.theke().orElse(null),
                SchmiedBefehle.ueberBukkit(() -> figurenklaenge.erfolg()), sprache,
                getLogger(), uhr::millis);
        // Stumm graviert nicht [08.12.2026, F3] - die Strafwache wird beim Aufruf gelesen.
        schmiedBefehle.gibStummfrage(wer -> strafwache == null ? List.of()
                : strafwache.absageFuerChat(wer, Spielername.von(wer)));
        // Die Spezialwerkzeuge [08.12.2026, E3, J5a]: DIESELBE Kasse und derselbe Zug; Kauf
        // und Ersatz buchen WERKZEUG_*, die Reparatur SCHMIED_REPARATUR. NUR BEIM START.
        Werkzeugliste.Ergebnis werkzeugliste = Werkzeugliste.ausKonfiguration(getConfig());
        werkzeugliste.klagen().forEach(getLogger()::severe);
        werkzeugliste.bericht().forEach(getLogger()::info);
        werkzeugbuch = new de.freimarken.kern.Werkzeugbuch(werkzeugablage, kasse, zug,
                werkzeugliste::werte, uhr::instant);
        werkzeugbuch.gibSteuersperre(steuerweiche);
        schmiedBefehle.setzeWerkzeuge(werkzeugbuch);
        getServer().getPluginManager().registerEvents(schmiedBefehle, this);
        // Der Werkzeugschutz [J5b]: Weissliste der Inventare, Vanilla-Wege, Tod.
        getServer().getPluginManager().registerEvents(new Werkzeugschutz(), this);
        if (!schmiedBefehle.hatTheke()) {
            // Die Werkstatt-Sperren nehmen jeden Vanilla-Weg - ohne Theke gibt es dann
            // gar keine Reparatur. Das muss im Startlauf auffallen.
            getLogger().severe("Schmied: keine Theke (" + Schmiedeliste.PFAD_THEKE
                    + " fehlt oder die Welt " + liste.welt() + " ist nicht geladen) - mit"
                    + " aktiven Werkstatt-Sperren gibt es NIRGENDS eine Reparatur.");
        }
        schmiedaushang = new Schmiedaushang(schmiedwelt, liste.tafel().orElse(null), sprache,
                liste.werte());
        if (schmiedaushang.hatTafel()) {
            getServer().getPluginManager().registerEvents(schmiedaushang, this);
            schmiedaushang.stelle();
        }
    }

    /**
     * Baut den Befehlsbaum von {@code /funde} - im Ereignis, nicht im onEnable.
     *
     * <p>Die Namenssuche findet auch einen lange Abwesenden: Zuruecksetzen ist eine
     * Verwaltungstat, und gemeint ist oft genau der, der gerade nicht da ist.
     */
    private FundBefehle fundBefehle() {
        return new FundBefehle(fundbuch, sprache, Spielername::kennungAuchAbwesend,
                getLogger());
    }

    /**
     * Baut den Befehlsbaum von {@code /team} - im Ereignis, nicht im onEnable.
     *
     * <p>Dieselbe Form und derselbe Grund wie bei {@link #berufeBefehle}. Die ZWEI
     * NAMENSNAEHTE gehen ueber {@link Spielername}: {@code kennungAuchAbwesend}, weil
     * eine Rolle fast immer an jemanden vergeben wird, der gerade nicht zusieht, und
     * {@code von} fuer den Rueckweg. Beide holen ihre Antwort aus {@code Bukkit}, und
     * genau deswegen sind sie Naehte - hinter ihnen laeuft jeder Zweig des Befehls durch
     * eine Probe.
     *
     * <p>Die WERTE kommen als Abfrage und nicht als Wert, wie bei
     * {@code FreistadtBefehle}: Die Rollen und die Zone stehen in der {@code config.yml},
     * und {@code /freimarken neuladen} muss sie erreichen. Ein hier festgehaltenes
     * Exemplar waere nach dem ersten Neuladen die alte Datei - und dann vergaebe
     * {@code /team gib} eine Rolle mit den Rechten von vorhin.
     */
    private TeamBefehle teamBefehle() {
        return new TeamBefehle(new Teambuch(teamablage,
                () -> wirtschaft.werte().team()), sprache,
                Spielername::kennungAuchAbwesend, Spielername::von, uhr::instant,
                () -> wirtschaft.werte().zeit().zone(),
                // DIE RECHTEHAND: Sie setzt die Rechte SOFORT neu, nicht erst beim
                // naechsten Spielzeittakt. Vorher behielt ein Moderator, dem die Rolle
                // entzogen wurde, seine Strafrechte bis zu zehn Minuten - waehrend die
                // Antwort dem Verwalter GENOMMEN meldete.
                //
                // Ueber die Rangwache und nicht mit einem eigenen Anhaengsel: Bukkits
                // PermissionAttachment wird ERSETZT und nicht ergaenzt, ein zweiter
                // Setzer loeschte also die Rangrechte. Rangwache.vergibNeu vereint
                // beide Quellen in einem Zug (Rechtebuendel).
                wer -> {
                    org.bukkit.entity.Player spieler = getServer().getPlayer(wer);
                    if (spieler != null && rangwache != null) {
                        rangwache.vergibNeu(spieler);
                    }
                },
                getLogger());
    }

    /**
     * Baut den Befehlsbaum von {@code /melden} - im Ereignis, nicht im onEnable.
     *
     * <p>Dieselbe Form und derselbe Grund wie bei {@link #berufeBefehle}. Vier Naehte
     * gehen ueber Bukkit und sind darum hereingegeben:
     * {@code kennungAuchAbwesend} (ein Griefer verschwindet, bevor man ihn meldet),
     * {@link Spielername#von} fuer den Rueckweg, der ORT des Melders (daran haengt das
     * Hinspringen) und der ANSAGEKREIS - die anwesenden Moderatoren.
     *
     * <p>Der Ansagekreis fragt {@code freimarken.meldungen} und nicht eine Teamrolle:
     * Wer Meldungen bearbeiten darf, soll von einer neuen erfahren - unabhaengig davon,
     * aus welcher Quelle sein Recht kommt.
     */
    private MeldeBefehle meldeBefehle() {
        return new MeldeBefehle(new Meldebuch(meldeablage,
                () -> wirtschaft.werte().melden(), MeldungBefehle.RECHT), sprache,
                Spielername::kennungAuchAbwesend,
                spieler -> new MeldeBefehle.Ort(spieler.getWorld().getName(),
                        spieler.getLocation().getBlockX(),
                        spieler.getLocation().getBlockY(),
                        spieler.getLocation().getBlockZ()),
                () -> {
                    List<net.kyori.adventure.audience.Audience> kreis =
                            new java.util.ArrayList<>();
                    for (org.bukkit.entity.Player wer : getServer().getOnlinePlayers()) {
                        if (wer.hasPermission(MeldungBefehle.RECHT)) {
                            kreis.add(wer);
                        }
                    }
                    return kreis;
                },
                Spielername::von, uhr::instant, getLogger());
    }

    /**
     * Baut den Befehlsbaum von {@code /meldung} - im Ereignis, nicht im onEnable.
     *
     * <p>Die REISEHAND geht ueber dasselbe {@code Reise.fuehre}, das auch {@code /warp}
     * benutzt: Wartezeit, Rueckweg und Hindernisse gelten damit genauso. Ein eigenes
     * {@code teleport} hier waere ein zweiter Reiseweg - und dann gilt die Wartezeit fuer
     * den einen und nicht fuer den anderen.
     *
     * <p>Sie gibt {@code false}, wenn es die Welt nicht mehr gibt. Das kommt vor: Eine
     * Meldung aus Kornmark ueberlebt den Reset der Welt, und eine aus einer
     * abgeschalteten Welt ueberlebt die Aenderung der {@code config.yml}. Ist
     * {@code reise} null - der Start ist vorher abgebrochen -, gilt dasselbe: Der
     * Moderator liest, dass dorthin kein Weg fuehrt, und keinen Absturz.
     */
    private MeldungBefehle meldungBefehle() {
        return new MeldungBefehle(new Meldebuch(meldeablage,
                () -> wirtschaft.werte().melden(), MeldungBefehle.RECHT), sprache,
                Spielername::von,
                (wer, welt, x, y, z, ziel) -> {
                    org.bukkit.World gefunden = getServer().getWorld(welt);
                    if (gefunden == null || reise == null) {
                        return false;
                    }
                    reise.fuehre(wer, new org.bukkit.Location(gefunden, x + 0.5, y,
                            z + 0.5), ziel);
                    return true;
                },
                uhr::instant, getLogger());
    }

    /**
     * Baut den Befehlsbaum von {@code /portal} - im Ereignis, nicht im onEnable.
     *
     * <p>Die LAGE kommt als drei Fragen herein und nicht als halbes Plugin: Was
     * der Befehl braucht, steht seit dem Start fest - die Ankunftswelt, die Namen
     * der Welten und die Kante der Ankunftswelt. Mit diesen drei laeuft jeder
     * Zweig in einer Probe durch, ohne Server.
     *
     * <p>Das TORBUCH ist dasselbe Exemplar, das die Torwache fragt. Zwei Buecher
     * waeren zwei Wahrheiten: Ein gesetztes Tor stuende in der Datei und wirkte
     * nicht.
     */
    private PortalBefehle portalBefehle() {
        return new PortalBefehle(torbuch, new PortalBefehle.Lage() {
            @Override
            public String ankunftswelt() {
                return ankunftsweltName;
            }

            @Override
            public java.util.Set<String> welten() {
                return java.util.Set.copyOf(angaben.keySet());
            }

            @Override
            public Integer kanteDerAnkunftswelt() {
                Weltangabe angabe = angaben.get(ankunftsweltName);
                return angabe == null ? null : angabe.kante();
            }
        }, sprache, getLogger());
    }

    /**
     * Baut den Befehlsbaum von {@code /einsehen} - im Ereignis, nicht im onEnable.
     *
     * <p>Er braucht wenig: den Stand, die Sprache, die Uhr und die Zone. Keine Ablage,
     * keine Namenssuche - Einsehen betrifft immer den Tippenden selbst, und ein Zustand
     * fuer einen anderen waere ein Recht, das man jemandem aufdraengt.
     */
    private EinsichtBefehle einsichtBefehle() {
        return new EinsichtBefehle(einsichtsstand, sprache, uhr::instant,
                () -> wirtschaft.werte().zeit().zone(), getLogger());
    }

    /**
     * Baut den Befehlsbaum von {@code /verknuepfen} - im Ereignis, nicht im onEnable
     * [Schritt 17].
     *
     * <p>Er braucht die Regel aus {@link #richteSpielzeitEin} - dieselbe, deren
     * Tageslauf im Takt mitfaehrt -, die Sprache und die Uhr.
     */
    private VerknuepfBefehle verknuepfBefehle() {
        return new VerknuepfBefehle(verknuepfung, sprache, uhr::instant, getLogger());
    }

    /**
     * Baut den Befehlsbaum von {@code /gutschein} - im Ereignis, nicht im onEnable
     * [Plan 12b.7].
     *
     * <p>Auf DIESELBE Goldkasse wie {@code /mark muenzhaus} und die Freischaltung:
     * Eine zweite waere ein zweites Konto in derselben Waehrung. Die Uhr ist die eine
     * des Plugins, die Messuhr der Bremse {@code System::nanoTime}.
     */
    private GutscheinBefehle gutscheinBefehle() {
        return new GutscheinBefehle(freischaltablage, goldkasse, sprache, uhr::instant,
                System::nanoTime, getLogger(), zug, codegeheimnis());
    }

    /**
     * Das gemeinsame Geheimnis der Verknuepf- und Gutscheincodes [S48] - EINMAL je Start
     * aus {@code plugins/Freimarken/code.geheimnis} gelesen. Die Datei legt der Manager vor
     * dem Start hin; sie steht mit Absicht NICHT in der config.yml, die der Manager an vielen
     * Stellen zeigt. Fehlt sie, bleibt es bei SHA-256 wie bisher - eine Warnzeile, kein
     * Abbruch. Der Inhalt steht in keiner Zeile.
     */
    private Codegeheimnis codegeheimnis() {
        if (codegeheimnis == null) {
            java.io.File datei = new java.io.File(getDataFolder(), Codegeheimnis.DATEI);
            codegeheimnis = Codegeheimnis.lies(datei.toPath());
            if (codegeheimnis.da()) {
                getLogger().info("Codegeheimnis geladen: Verknuepf- und Gutscheincodes"
                        + " mit HMAC-SHA256.");
            } else {
                getLogger().warning("Kein brauchbares Codegeheimnis (" + Codegeheimnis.DATEI
                        + (datei.isFile() ? " unbrauchbar" : " fehlt") + ") - Verknuepf-"
                        + " und Gutscheincodes wie bisher mit SHA-256. Der Manager legt die"
                        + " Datei vor dem naechsten Start hin.");
            }
        }
        return codegeheimnis;
    }

    /**
     * Baut die Befehlsbaeume von {@code /strafe} und {@code /bannliste} - im Ereignis,
     * nicht im onEnable.
     *
     * <p><b>Die TEAMFRAGE geht an die Teamablage und nicht an Bukkit</b>, und das ist
     * die tragende Naht dieses Befehls: Der Betroffene kann offline sein, und offline
     * hat niemand Rechte. Mit einer Rechtemenge als Grundlage waere jeder Abwesende
     * ungeschuetzt - und das ist genau der Augenblick, in dem man einen Kollegen bannt.
     *
     * <p>Eine Stoerung der Teamablage gibt {@code true}: Wer nicht weiss, ob der
     * Betroffene im Team ist, soll die Strafe NICHT verhaengen. Von zwei Fehlern der,
     * der sich zuruecknehmen laesst. Ist die Teamablage null - der Start ist vorher
     * abgebrochen -, gilt dasselbe.
     *
     * <p><b>Der ANSAGEKREIS sind ALLE Anwesenden</b>, anders als bei {@code /melden},
     * wo nur die Moderatoren mitlesen: Eine Strafe ist oeffentlich, und Plan 12c.4
     * macht sogar die Bannliste oeffentlich. Wer zusieht, wie jemand grieft, und nichts
     * geschieht, meldet beim naechsten Mal nicht.
     */
    private StrafBefehle strafBefehle() {
        return new StrafBefehle(new Strafbuch(strafablage,
                () -> wirtschaft.werte().strafen(), StrafBefehle.RECHTE,
                this::imTeam), sprache,
                Spielername::kennungAuchAbwesend,
                this::imTeam,
                () -> {
                    List<net.kyori.adventure.audience.Audience> kreis =
                            new java.util.ArrayList<>(getServer().getOnlinePlayers());
                    return kreis;
                },
                new StrafBefehle.Spielerhand() {
                    @Override
                    public boolean wirfHinaus(java.util.UUID wer,
                            net.kyori.adventure.text.Component zeile) {
                        org.bukkit.entity.Player spieler = getServer().getPlayer(wer);
                        if (spieler == null) {
                            return false;
                        }
                        // kick und nicht kickPlayer: Jenes ist seit Paper 1.20
                        // abgekuendigt und nimmt einen String. Die Zeile ist ein
                        // Component mit Farben aus der Sprachdatei.
                        spieler.kick(zeile);
                        return true;
                    }

                    @Override
                    public boolean sage(java.util.UUID wer,
                            net.kyori.adventure.text.Component zeile) {
                        org.bukkit.entity.Player spieler = getServer().getPlayer(wer);
                        if (spieler == null) {
                            return false;
                        }
                        spieler.sendMessage(zeile);
                        return true;
                    }
                },
                Spielername::von, uhr::instant,
                () -> wirtschaft.werte().zeit().zone(), getLogger());
    }

    /**
     * Baut den Befehlsbaum von {@code /markt} - im Ereignis, nicht im onEnable.
     *
     * <p>Dieselbe Form und derselbe Grund wie bei {@link #berufeBefehle}.
     *
     * <p><b>Die ANKUNFTSWELT braucht dieser Befehl seit dem 10.11.2026 nicht mehr.</b>
     * Sie war der Ort des Bundesmarktes und damit die Pruefung "bist du in Altfurt?" vor
     * jedem {@code /markt verkaufen}. Der Zweig ist weggefallen - verkauft wird am
     * Schild -, und ein Schild steht, wo es steht. Das ist eine schaerfere Ortsangabe,
     * als eine Weltpruefung je war.
     *
     * <p><b>Dafuer braucht er die SHOPABLAGE</b>: Seit die Tafel {@code bundesmarkt.ankauf}
     * gefallen ist, zeigt {@code /markt} die Staende selbst - und die stehen in der
     * Datenbank. Darum wird dieser Befehl erst gebaut, nachdem die Shops gelesen sind;
     * {@code richteShopsEin} laeuft vorher, und ohne lesbare Shops ist das Feld leer.
     */
    private MarktBefehle marktBefehle() {
        return new MarktBefehle(shopablage, wirtschaft, kasse, uhr, sprache,
                getLogger(), () -> werbebuch).mitWeltnamen(this::weltAnzeigeFuer);
    }

    /**
     * [R50 D50] Wie eine Welt in einer Zeile fuer Spieler heisst: ihr
     * {@code welten.<welt>.anzeigename}, sonst der Weltname ohne Namensraum. Vorher zeigten
     * {@code /markt} und {@code /shop liste} den Schluessel mit Namensraum
     * ({@code freimarken:markstadt}). Die Welten stehen erst nach dem Start; gefragt wird
     * beim Gebrauch.
     */
    private String weltAnzeigeFuer(String schluessel) {
        for (Map.Entry<String, Weltangabe> e : angaben.entrySet()) {
            if (weltschluessel(e.getKey()).equals(schluessel)) {
                return Ankunftswache.weltanzeige(e.getValue(), schluessel);
            }
        }
        return Ankunftswache.weltanzeige(null, schluessel);
    }

    /**
     * Der erste Beruf der Einstellungsdatei, zu dem die Sprachdatei kein Wort hat.
     *
     * <p>In EINE Richtung geprueft und nicht in beide: Ein Wort ohne Beruf ist harmlos -
     * es ist eine Zeile, die nicht wirkt, und der Bericht von {@code /freimarken neuladen}
     * nennt sie. Ein Beruf ohne Wort dagegen laesst den ersten {@code /beruf} in einen
     * Wurf laufen, mitten im Spiel.
     *
     * @return der Schluessel, oder {@code null}, wenn jeder Beruf ein Wort hat
     */
    private String ersterBerufOhneWort() {
        for (String beruf : berufe.berufe()) {
            if (!sprachstand.buch().saetze().containsKey(new Berufsname(beruf).pfad())) {
                return beruf;
            }
        }
        return null;
    }

    private void registriereBefehle() {
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, ereignis -> {
            var verzeichnis = ereignis.registrar();
            Set<String> angemeldet = new TreeSet<>();
            // Die Beschreibungen kommen aus sprache-vorlage.yml, Abschnitt
            // befehl.beschreibung. Dass das zeitlich geht, ist belegt: Dieser Lambda
            // laeuft NACH onEnable (dasselbe sagt der Kommentar zu spielzeitBefehle), das
            // Feld sprache steht also. Dass eine Aenderung daran erst nach einem Neustart
            // wirkt, steht in Sprachstand.NUR_BEIM_START - und /freimarken neuladen sagt
            // es in jeder Antwort.
            angemeldet.addAll(verzeichnis.register(bundBefehle().freimarken(),
                    sprache.wort(BundSatz.BEFEHL_FREIMARKEN, Einsatz.keine()),
                    List.of("fm")));
            // /p und /konto stehen so im Plan (Abschnitt 11, [entschieden]); /pz bleibt
            // als zweite Kurzform, weil sie schon im Umlauf ist.
            //
            // Zweispurig deutsch und englisch [entschieden 02.11.2026]: Viele Spieler
            // kommen von englischsprachigen Servern und tippen /plot und /balance, bevor
            // sie /parzelle lesen. Ein zweiter Name kostet eine Zeile; eine Fehlmeldung
            // auf einen Befehl, den jeder kennt, kostet den ersten Eindruck. Die Sprache
            // der MELDUNGEN ist davon unberuehrt - sie haengt an der Sprachdatei aus Plan
            // Abschnitt 13 und wird spaeter je Spieler waehlbar.
            angemeldet.addAll(verzeichnis.register(befehle.parzelle(),
                    sprache.wort(BundSatz.BEFEHL_PARZELLE, Einsatz.keine()),
                    List.of("p", "pz", "plot")));
            angemeldet.addAll(verzeichnis.register(befehle.mark(),
                    sprache.wort(BundSatz.BEFEHL_MARK, Einsatz.keine()),
                    List.of("konto", "balance", "bal")));
            angemeldet.addAll(verzeichnis.register(handelBefehle.handel(),
                    sprache.wort(BundSatz.BEFEHL_HANDEL, Einsatz.keine()),
                    List.of("trade")));
            angemeldet.addAll(verzeichnis.register(warpBefehle.warp(),
                    sprache.wort(BundSatz.BEFEHL_WARP, Einsatz.keine())));
            // /home als zweiter Name, dieselbe Linie wie plot und balance [07.12.2026].
            angemeldet.addAll(verzeichnis.register(heimatBefehle.zuhause(),
                    sprache.wort(BundSatz.BEFEHL_ZUHAUSE, Einsatz.keine()),
                    List.of("home")));
            angemeldet.addAll(verzeichnis.register(rueckwegBefehle.zurueck(),
                    sprache.wort(BundSatz.BEFEHL_ZURUECK, Einsatz.keine()),
                    List.of("back")));
            angemeldet.addAll(verzeichnis.register(anfragenBefehle.tpa(),
                    sprache.wort(BundSatz.BEFEHL_TPA, Einsatz.keine())));
            angemeldet.addAll(verzeichnis.register(anfragenBefehle.tpahere(),
                    sprache.wort(BundSatz.BEFEHL_TPAHERE, Einsatz.keine()),
                    List.of("tpaher", "einladen")));
            // Die Kurzformen sind die Schreibweisen aus dem Chat: Wer tpaaccept tippt,
            // soll nicht lesen, dass es den Befehl nicht gibt.
            angemeldet.addAll(verzeichnis.register(anfragenBefehle.tpaccept(),
                    sprache.wort(BundSatz.BEFEHL_TPACCEPT, Einsatz.keine()),
                    List.of("tpaaccept", "annehmen")));
            angemeldet.addAll(verzeichnis.register(anfragenBefehle.tpdeny(),
                    sprache.wort(BundSatz.BEFEHL_TPDENY, Einsatz.keine()),
                    List.of("tpdecline", "ablehnen")));
            // /job als zweiter Name, derselbe Grund wie bei /plot und /balance: Wer von
            // einem englischsprachigen Server kommt, tippt ihn, bevor er /beruf liest.
            angemeldet.addAll(verzeichnis.register(berufeBefehle().beruf(),
                    sprache.wort(BundSatz.BEFEHL_BERUF, Einsatz.keine()),
                    List.of("job")));
            // /fertigkeiten [P44] - dieselbe Uebersicht wie /beruf fertigkeiten, am selben
            // Exemplar und mit demselben Recht.
            angemeldet.addAll(verzeichnis.register(berufeBefehle().fertigkeiten(),
                    sprache.wort(BundSatz.BEFEHL_FERTIGKEITEN, Einsatz.keine()),
                    List.of()));
            // /menue als zweiter Name: Der Plan schreibt /menu, und wer deutsch tippt,
            // schreibt das e dahinter. Beide Namen kosten nichts und ersparen ein
            // "unbekannter Befehl" im ersten Augenblick eines Neulings.
            angemeldet.addAll(verzeichnis.register(menueBefehle().menu(),
                    sprache.wort(BundSatz.BEFEHL_MENU, Einsatz.keine()),
                    List.of("menue")));
            // /regeln und /hilfe [21.11.2026] - die zwei Befehle, auf die das
            // Hauptmenue schon zeigt. Beide stehen in Plan 11.1, und beide sind fuer
            // jeden: Wer die Regeln nicht lesen darf, kann sich nicht an sie halten.
            //
            // /rules als zweiter Name, dieselbe Linie wie plot, balance, job und rank.
            //
            // KEIN zweiter Name "help" fuer /hilfe, und das ist gemessen und nicht
            // vermutet: Den Namen hat der Server selbst. Ein zweiter Anbieter landet im
            // Namensraum des Plugins (freimarken:help), und wer /help tippt, bekaeme
            // weiter die alphabetische Wand von Paper - eine Verwechslung, die man nicht
            // sieht, weil beides etwas anzeigt.
            angemeldet.addAll(verzeichnis.register(regelnBefehle().regeln(),
                    sprache.wort(BundSatz.BEFEHL_REGELN, Einsatz.keine()),
                    List.of("rules")));
            // /hilfe ist seit F32 [10.12.2026] ein Mini-Wiki (/hilfe befehle zeigt die
            // Liste), und /wiki daneben gibt den Link aufs Spieler-Wiki. Beide aus EINEM
            // Exemplar: dieselben Themen, dieselbe Adresse. /help lenkt die
            // Hilfeumlenkung um (richteHilfeEin) - kein zweiter Name, siehe oben.
            HilfeBefehle hilfeBefehle = new HilfeBefehle(sprache, () -> hilfewerte);
            angemeldet.addAll(verzeichnis.register(hilfeBefehle.hilfe(),
                    sprache.wort(BundSatz.BEFEHL_HILFE, Einsatz.keine()),
                    List.of()));
            angemeldet.addAll(verzeichnis.register(hilfeBefehle.wiki(),
                    sprache.wort(BundSatz.BEFEHL_WIKI, Einsatz.keine()),
                    List.of()));
            // /lotterie [22.11.2026, Schritt 14] mit /lottery als zweitem Namen -
            // dieselbe Linie wie plot, balance, job und rank: Wer von einem
            // englischsprachigen Server kommt, tippt ihn zuerst.
            //
            // Die Pruefung auf null faengt den Fall, dass der Start vorher abgebrochen
            // ist. Ohne sie wuerfe die Anmeldung, und dann fehlten AUCH die Befehle
            // darunter - ein Fehler in der Lotterie nahm die halbe Befehlsliste mit.
            if (lotterieBefehle != null) {
                angemeldet.addAll(verzeichnis.register(lotterieBefehle.lotterie(),
                        sprache.wort(BundSatz.BEFEHL_LOTTERIE, Einsatz.keine()),
                        List.of("lottery")));
            }
            // /wettbewerb [22.11.2026, Schritt 14] mit /contest als zweitem Namen -
            // dieselbe Linie wie plot, balance, job, rank und lottery.
            if (wettbewerbBefehle != null) {
                angemeldet.addAll(verzeichnis.register(wettbewerbBefehle.wettbewerb(),
                        sprache.wort(BundSatz.BEFEHL_WETTBEWERB, Einsatz.keine()),
                        List.of("contest")));
            }
            // /funde [05.12.2026] mit /eastereggs als zweitem Namen - dieselbe Linie wie
            // lottery und contest: So heissen Fundstuecke auf jedem englischsprachigen
            // Server. Die Pruefung auf null faengt den abgebrochenen Start, wie bei /team.
            if (fundbuch != null) {
                angemeldet.addAll(verzeichnis.register(fundBefehle().funde(),
                        sprache.wort(BundSatz.BEFEHL_FUNDE, Einsatz.keine()),
                        List.of("eastereggs")));
            }
            // /rennen [05.12.2026] mit /race als zweitem Namen - dieselbe Linie wie
            // eastereggs und contest. Die Pruefung auf null faengt den abgebrochenen Start.
            if (rennBefehle != null) {
                angemeldet.addAll(verzeichnis.register(rennBefehle.rennen(),
                        sprache.wort(BundSatz.BEFEHL_RENNEN, Einsatz.keine()),
                        List.of("race")));
            }
            // /jagd [06.12.2026] - die Schnitzeljagd, ohne zweiten Namen: "hunt" belegt
            // anderswo schon etwas. Die Pruefung auf null faengt den abgebrochenen Start.
            if (jagdBefehle != null) {
                angemeldet.addAll(verzeichnis.register(jagdBefehle.jagd(),
                        sprache.wort(BundSatz.BEFEHL_JAGD, Einsatz.keine()), List.of()));
            }
            // /weg [06.12.2026] - ohne zweiten Namen: "path" und "way" belegt anderswo schon
            // etwas. Die Pruefung auf null faengt den abgebrochenen Start.
            if (wegBefehle != null) {
                angemeldet.addAll(verzeichnis.register(wegBefehle.weg(),
                        sprache.wort(BundSatz.BEFEHL_WEG, Einsatz.keine()), List.of()));
            }
            // /steuer [07.12.2026] mit /tax als zweitem Namen - dieselbe Linie wie plot und
            // balance. Die Pruefung auf null faengt den abgebrochenen Start.
            if (steuerBefehle != null) {
                angemeldet.addAll(verzeichnis.register(steuerBefehle.steuer(),
                        sprache.wort(BundSatz.BEFEHL_STEUER, Einsatz.keine()),
                        List.of("tax")));
            }
            // /spenden und /bundesprojekt [07.12.2026] - die Bundesprojekte. Die
            // Pruefung auf null faengt den abgebrochenen Start.
            if (spendenBefehle != null) {
                angemeldet.addAll(verzeichnis.register(spendenBefehle.spenden(),
                        sprache.wort(BundSatz.BEFEHL_SPENDEN, Einsatz.keine()),
                        List.of()));
                angemeldet.addAll(verzeichnis.register(spendenBefehle.bundesprojekt(),
                        sprache.wort(BundSatz.BEFEHL_BUNDESPROJEKT, Einsatz.keine()),
                        List.of()));
            }
            // /schmied [07.12.2026, C2]. Die Pruefung auf null faengt den abgebrochenen
            // Start.
            if (schmiedBefehle != null) {
                angemeldet.addAll(verzeichnis.register(schmiedBefehle.schmied(),
                        sprache.wort(BundSatz.BEFEHL_SCHMIED, Einsatz.keine()),
                        List.of()));
            }
            // /bankfach [07.12.2026, C3] - der Rueckfall zum Kaemmerer.
            if (bankfachBefehle != null) {
                angemeldet.addAll(verzeichnis.register(bankfachBefehle.bankfach(),
                        sprache.wort(BundSatz.BEFEHL_BANKFACH, Einsatz.keine()),
                        List.of()));
            }
            // /werbung [07.12.2026, C4] - der Rueckfall zum Marktvogt.
            if (werbungBefehle != null) {
                angemeldet.addAll(verzeichnis.register(werbungBefehle.werbung(),
                        sprache.wort(BundSatz.BEFEHL_WERBUNG, Einsatz.keine()),
                        List.of()));
            }
            // /rundgang [05.12.2026] mit /tour als zweitem Namen - dieselbe Linie wie race
            // und eastereggs. Die Pruefung auf null faengt den abgebrochenen Start.
            if (rundgangBefehle != null) {
                angemeldet.addAll(verzeichnis.register(rundgangBefehle.rundgang(),
                        sprache.wort(BundSatz.BEFEHL_RUNDGANG, Einsatz.keine()),
                        List.of("tour")));
            }
            angemeldet.addAll(verzeichnis.register(terminBefehle.termine(),
                    sprache.wort(BundSatz.BEFEHL_TERMINE, Einsatz.keine()),
                    List.of("events")));
            // /rank als zweiter Name, dieselbe Linie wie plot, balance und job: Wer von
            // einem englischsprachigen Server kommt, tippt ihn zuerst. Ein Spieler, der
            // "unbekannter Befehl" liest, sucht die Rangleiter nicht weiter.
            angemeldet.addAll(verzeichnis.register(rangBefehle().rang(),
                    sprache.wort(BundSatz.BEFEHL_RANG, Einsatz.keine()),
                    List.of("rank")));
            // /team [Schritt 16a Teil A] - Teamrollen vergeben und nachsehen. KEIN
            // Zweitname: Ein Betreiberwerkzeug braucht keine zweite Schreibweise, und
            // "staff" waere der Name, den jedes andere Plugin auch belegt.
            //
            // Die Pruefung auf null faengt den Fall, dass der Start vorher abgebrochen
            // ist - dieselbe Linie wie bei der Lotterie. Ohne sie fehlten AUCH die
            // Befehle darunter.
            if (teamablage != null) {
                angemeldet.addAll(verzeichnis.register(teamBefehle().team(),
                        sprache.wort(BundSatz.BEFEHL_TEAM, Einsatz.keine()),
                        List.of()));
            }
            // /melden und /meldung [Schritt 16a Teil C]. ZWEI Befehle und nicht
            // einer mit Zweigen: Sie haben verschiedene Rechte, verschiedene
            // Leserschaften und verschiedene Gattungen - der eine gibt etwas ab, der
            // andere arbeitet eine Liste durch. Ein gemeinsamer Baum haette den
            // Melder durch die Moderationszweige tippen lassen.
            //
            // /report als Zweitname fuer /melden, dieselbe Linie wie plot, balance
            // und job: Wer von einem englischsprachigen Server kommt, tippt ihn
            // zuerst - und wer im Augenblick eines Vorfalls "unbekannter Befehl"
            // liest, meldet ihn nicht.
            if (meldeablage != null) {
                angemeldet.addAll(verzeichnis.register(meldeBefehle().melden(),
                        sprache.wort(BundSatz.BEFEHL_MELDEN, Einsatz.keine()),
                        List.of("report")));
                angemeldet.addAll(verzeichnis.register(meldungBefehle().meldung(),
                        sprache.wort(BundSatz.BEFEHL_MELDUNG, Einsatz.keine()),
                        List.of()));
            }
            // /bugreport [27.12.2026]: Fehler im Spiel melden, bearbeitet im Manager.
            if (fehlerablage != null) {
                angemeldet.addAll(verzeichnis.register(fehlerBefehle().bugreport(),
                        sprache.wort(BundSatz.BEFEHL_BUGREPORT, Einsatz.keine()),
                        List.of("bug")));
            }
            // /strafe und /bannliste [Schritt 16a Teil B]. ZWEI Befehle, aber anders
            // getrennt als bei /melden und /meldung: Dort waren es zwei
            // Leserschaften, hier sind es die SELBEN Moderatoren - darum hat /strafe
            // seine Arten als ZWEIGE. /bannliste ist der eigene Befehl, weil sie nach
            // Plan 12c.4 fuer jeden ist.
            //
            // KEINE Zweitnamen auf /ban, /kick oder /mute: Vanilla hat /ban und
            // /kick selbst, und Paper vergibt den kurzen Namen dann je nach
            // Registrierungsreihenfolge. Ein Moderator, der /kick tippt und Vanillas
            // Fassung erreicht, liest "You do not have permission" - er ist kein
            // Operator - und glaubt, der Rauswurf sei gescheitert. Die deutschen
            // Namen kollidieren mit nichts.
            // /einsehen [Teil D] - ein eigener Wurzelbefehl und kein Zweig von
            // /strafe: Einsehen ist keine Strafe. Es ist das Werkzeug, mit dem man
            // herausfindet, ob eine noetig ist, und es hat eine andere Leserschaft -
            // ein Helfer mit Blockbuchrecht kann es brauchen, ohne strafen zu duerfen.
            angemeldet.addAll(verzeichnis.register(einsichtBefehle().einsehen(),
                    sprache.wort(BundSatz.BEFEHL_EINSEHEN, Einsatz.keine()),
                    List.of()));
            // /verknuepfen [Schritt 17] - der Einmalcode fuer die Spielerseite. KEIN
            // Zweitname: "link" belegen andere Plugins, und eine Verwechslung hiesse
            // hier, dass ein Spieler einen fremden Dienst mit seinem Konto verbindet.
            // Die Pruefung auf null faengt den abgebrochenen Start, wie bei /team.
            if (verknuepfung != null) {
                angemeldet.addAll(verzeichnis.register(verknuepfBefehle().verknuepfen(),
                        sprache.wort(BundSatz.BEFEHL_VERKNUEPFEN, Einsatz.keine()),
                        List.of()));
            }
            // /gutschein [Plan 12b.7] - einen Gutschein aus dem Shop ohne Abo
            // einloesen. Unabhaengig vom Shop-Schalter: Ein verkaufter Gutschein bleibt
            // einloesbar. KEIN Zweitname: "redeem" und "code" belegen andere Plugins.
            // Die Pruefung auf null faengt den abgebrochenen Start, wie bei /team.
            if (freischaltablage != null) {
                angemeldet.addAll(verzeichnis.register(gutscheinBefehle().gutschein(),
                        sprache.wort(BundSatz.BEFEHL_GUTSCHEIN, Einsatz.keine()),
                        List.of()));
            }
            // /portal [25.11.2026] - ein eigener Wurzelbefehl und kein Zweig von
            // /freimarken: Er wird IM SPIEL getippt, an dem Ort, an dem das Tor
            // stehen soll. Ein Verwaltungszweig, den man nur mit einem Ort tippen
            // kann, waere an der falschen Stelle.
            if (torbuch != null) {
                angemeldet.addAll(verzeichnis.register(portalBefehle().portal(),
                        sprache.wort(BundSatz.BEFEHL_PORTAL, Einsatz.keine()),
                        List.of()));
            }
            if (strafablage != null) {
                StrafBefehle strafen = strafBefehle();
                angemeldet.addAll(verzeichnis.register(strafen.strafe(),
                        sprache.wort(BundSatz.BEFEHL_STRAFE, Einsatz.keine()),
                        List.of()));
                angemeldet.addAll(verzeichnis.register(strafen.bannliste(),
                        sprache.wort(BundSatz.BEFEHL_BANNLISTE, Einsatz.keine()),
                        List.of()));
            }
            // /bundesmarkt als zweiter Name: Der Ort heisst so, und wer ihn sucht, tippt
            // seinen Namen und nicht die Abkuerzung.
            angemeldet.addAll(verzeichnis.register(marktBefehle().markt(),
                    sprache.wort(BundSatz.BEFEHL_MARKT, Einsatz.keine()),
                    List.of("bundesmarkt")));
            // /laden - die Einheiten ansehen, mieten, verlaengern, kuendigen. Kein
            // Zweitname: Plan 11.1 fuehrt genau einen Namen, und "markthalle" waere ein
            // zweiter Ort fuer dieselbe Liste.
            //
            // Die Mietdauer kommt als Abfrage und nicht als Zahl: Sie steht in der
            // Absage "noch zu frueh", und ein Neuladen muss sie erreichen.
            // Das Umbenennen [J7]: EIN Ablauf fuer /werder name, /laden name und
            // /freistadt umbenennen - Preise aus umbenennen.*, bezahlt vom Konto.
            de.freimarken.kern.Umbenennung umbenennung =
                    new de.freimarken.kern.Umbenennung(kasse, wirtschaft, zug, namensmerker);
            umbenennung.gibSteuersperre(steuerweiche);
            Umbenennbefehl umbenennbefehl = new Umbenennbefehl(umbenennung, sprache);
            angemeldet.addAll(verzeichnis.register(
                    new LadenBefehle(ladenverzeichnis, mietbuch, abholbuch, sprache,
                            weltschluessel(ladenwelt),
                            () -> wirtschaft.werte().laeden().dauerTage())
                            .mitUmbenennung(umbenennbefehl).laden(),
                    sprache.wort(BundSatz.BEFEHL_LADEN, Einsatz.keine()),
                    List.of()));
            // /freistadt - die Liste und das Gruenden. Das Buch kann null sein (die
            // Welt fehlt); der Befehl wird trotzdem angemeldet und sagt es dann. Ein
            // Befehl, den es je nach Einstellungsdatei gibt oder nicht, waere fuer einen
            // Spieler ein Fehler ohne Erklaerung.
            //
            // Die Hoechstzahl kommt als Abfrage und nicht als Zahl: Sie steht in der
            // Absage "du hast genug", und ein Neuladen muss sie erreichen.
            angemeldet.addAll(verzeichnis.register(
                    new FreistadtBefehle(freistadtbuch, kasse, sprache,
                            freistadtbuch == null ? "" : weltschluessel(freistadtwelt),
                            () -> wirtschaft.werte().freistaedte().hoechstzahl(),
                            () -> wirtschaft.werte().rangWerbung(),
                            // Die Zone als Abfrage, aus demselben Grund wie die
                            // Hoechstzahl und die Werbezeile: Sie steht in zeit.zone und
                            // ist neuladbar.
                            grundstuecksbuch, absteckbuch,
                            () -> wirtschaft.werte().zeit().zone(), getLogger())
                            .mitUmbenennung(umbenennbefehl)
                            // Der Shop folgt dem Grund beim Grundstueckskauf [B41]
                            .mitShopablage(() -> shopablage)
                            .mitShopfolge(shopfolge)
                            .mitStadtmenue(b -> freistadtBefehle = b, this::oeffneStadtmenue)
                            .mitStadtfiguren(this::stadtfigurenNeu)
                            // Nach dem Umbenennen die Karte [J7-Rest] - das FELD beim
                            // Aufruf gelesen, ohne Freistaedtewelt ist es null.
                            .mitKarte(() -> {
                                if (kartenlauf != null) {
                                    kartenlauf.jetzt(false);
                                }
                            }).freistadt(),
                    sprache.wort(BundSatz.BEFEHL_FREISTADT, Einsatz.keine()),
                    List.of()));
            // /shop - der SCHLUESSEL zu einer fremden Shopkiste. Der erste Befehl des
            // Shop-Bereichs ueberhaupt: Ein Kistenshop wird sonst durch ein Schild
            // angelegt und durch einen Klick bedient. Eine Freigabe ist aber eine
            // Abmachung zwischen zwei Menschen, und dafuer braucht es einen Namen, den
            // man tippt.
            //
            // Kein Zweitname: "chestshop" waere der eines fremden Plugins, und
            // "kistenshop" tippt niemand, der /shop sucht.
            angemeldet.addAll(verzeichnis.register(
                    ShopBefehle.ueberBukkit(shopablage, sprache, wirtschaft,
                            (wer, radius) -> shopwache == null ? null
                                    : shopwache.liesBundschilderEin(wer, radius),
                            getLogger())
                            // /shop loesen [B43 Nacharbeit]: derselbe Abbau wie beim Mietende.
                            .mitLoeser((w, x, y, z, wer) -> ladenshopsTeam == null ? null
                                    : ladenshopsTeam.loese(w, x, y, z, wer))
                            // Die Shopbesitzer-Meldung [K44 Nacharbeit]: als Halter, sie
                            // entsteht erst mit den Shops.
                            .mitWeltnamen(this::weltAnzeigeFuer)
                            .mitMeldung(() -> shopmeldung,
                                    new Menuehand(sprache, getLogger())::oeffne)
                            .shop(),
                    sprache.wort(BundSatz.BEFEHL_SHOP, Einsatz.keine()),
                    List.of()));
            // /werder - die eigenen Meerinseln und das Nehmen einer neuen [Schritt 10].
            // Das Buch kann null sein (die Welt fehlt); der Befehl wird trotzdem
            // angemeldet und sagt es dann - dieselbe Entscheidung wie bei /freistadt.
            //
            // Kein Zweitname: "insel" waere der zweite Ort fuer dieselbe Liste, und
            // Plan 2423 fuehrt genau einen Namen. Der Weltname geht MIT hinein, denn
            // die Absage "nur in Hafenwerder" nennt ihn - und zwar ohne Namensraum,
            // wie ein Spieler ihn tippt.
            //
            // Die Hoechstzahl kommt als Abfrage und nicht als Zahl: Sie steht in der
            // Absage "du hast genug", und ein Neuladen muss sie erreichen. Was ein RANG
            // daraufsetzt, holt der Befehl selbst aus den Rechten.
            werderBefehle = new WerderBefehle(inselbuch, kasse, sprache,
                            inselbuch == null ? "" : weltschluessel(inselwelt),
                            inselwelt,
                            () -> wirtschaft.werte().inseln().hoechstzahl(),
                            () -> wirtschaft.werte().rangWerbung())
                            .mitUmbenennung(umbenennbefehl)
                            .mitWahl(grundwahl, () -> welten.get(inselwelt));
            angemeldet.addAll(verzeichnis.register(werderBefehle.werder(),
                    sprache.wort(BundSatz.BEFEHL_WERDER, Einsatz.keine()),
                    List.of()));

            // /wolke - ein EIGENER Baum und kein Zweig am /werder [Schritt 11]. Der
            // Grund ist die Tiefe: Diese Welt hat fuenf Zweige und bekommt weitere
            // (Stufe, Herausforderungen, Biom, Zuruecksetzen). Als Unterbaum hiesse das
            // "/werder wolke herausforderung" - drei Worte, bevor etwas geschieht.
            //
            // Die REISE geht mit hinein, und das ist der Unterschied zu jedem anderen
            // Besitzbefehl: In einer Welt aus Leere steht man vor dem Nehmen nirgends
            // und nach dem Nehmen weiter auf der Ankunftsplattform. Ohne Reise waere
            // "deine Insel liegt auf Feld 3/-1" eine Auskunft ohne Weg.
            angemeldet.addAll(verzeichnis.register(
                    new WolkeBefehle(wolkenbuch, aufgabenbuch, Vorratshand::fuer,
                            wolkenpflege, kasse, sprache, this::setzeInsel,
                            // In "Reiseziel {ziel}:" der Anzeigename der Wolkenwelt
                            // [P44]; das Preisziel bleibt das Befehlswort wie bisher.
                            (wer, ziel, bezahlt) -> reise.fuehre(wer, ziel,
                                    WolkeBefehle.ARGUMENT,
                                    reise.weltname(ziel.getWorld(), WolkeBefehle.ARGUMENT),
                                    null, bezahlt
                                            ? reise.zumEigenen(wer, ziel.getWorld(),
                                                    de.freimarken.kern.Reisekostenwerte.Weg
                                                            .WOLKE_HEIM)
                                            : Reise.FREI, Reise.NACHHER_NICHTS),
                            wolkenbuch == null ? "" : weltschluessel(wolkenwelt),
                            () -> wirtschaft.werte().wolken().hoechstzahl(),
                            () -> wirtschaft.werte().rangWerbung()).wolke(),
                    sprache.wort(BundSatz.BEFEHL_WOLKE, Einsatz.keine()),
                    List.of()));

            // /auftrag [09.12.2026, A14] - Streit um Dienste entscheiden; nur das Team. Das
            // Buch wird beim Gebrauch gefragt (richteBahnAEin baut es spaeter).
            angemeldet.addAll(verzeichnis.register(
                    new AuftragBefehle(() -> auftragsbuch, Spielername::von, sprache,
                            getLogger(), auftragBote).auftrag(),
                    sprache.wort(BundSatz.BEFEHL_AUFTRAG, Einsatz.keine()),
                    List.of()));
            // BAHN-H44-BEFEHLE: /auktion [12.12.2026, H44b] - die einfache Auktion; der
            // Rueckfall zum Auktionator (menue: auktion), dessen Knoepfe genau diese Befehle
            // tippen. Das Haus wird beim Gebrauch gefragt (richteAuktionEin baut es).
            Spaeter auktionSpaeter = (ticks, was) ->
                    getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
            angemeldet.addAll(verzeichnis.register(
                    new AuktionBefehle(() -> auktionshaus, sprache, getLogger(), uhr::instant,
                            steuerweiche)
                            .gibFenster(new Dialogeingabe(sprache, auktionSpaeter, getLogger()).mitSperre(this::adresssperre),
                                    auktionSpaeter)
                            .gibAnsage(this::sendeAuktion).auktion(),
                    sprache.wort(BundSatz.BEFEHL_AUKTION, Einsatz.keine()),
                    List.of()));
            // /vorrat [10.12.2026, A31] - die eigene Verbrauchsware; der Rueckfall zum
            // Vorratshaendler. Der Kauf wird beim Gebrauch gefragt (richteBahnAEin baut ihn).
            // Der Ausruf [A32]: Stumm ruft nicht aus - die Strafwache wird beim Aufruf gelesen;
            // ohne Text oeffnet /vorrat ausruf das Eingabefenster.
            Spaeter vorratSpaeter = (ticks, was) ->
                    getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
            angemeldet.addAll(verzeichnis.register(
                    new VorratBefehle(() -> vorratskauf, sprache, getLogger(),
                            this::feuerwerkswelten, () -> spurhand, uhr::instant,
                            wer -> strafwache == null ? List.of()
                                    : strafwache.absageFuerChat(wer, Spielername.von(wer)),
                            this::drosselzeiten)
                            .gibFenster(new Dialogeingabe(sprache, vorratSpaeter, getLogger()).mitSperre(this::adresssperre),
                                    vorratSpaeter).vorrat(),
                    sprache.wort(BundSatz.BEFEHL_VORRAT, Einsatz.keine()),
                    List.of()));
            // /buendnis [11.12.2026, A39] - Buendnisse und Buendnis-Chat.
            if (buendnisBefehle != null) {
                angemeldet.addAll(verzeichnis.register(buendnisBefehle.buendnis(),
                        sprache.wort(BundSatz.BEFEHL_BUENDNIS, Einsatz.keine())));
            }
            // BAHN-A-BEFEHLE: neue Eintraege direkt UEBER dieser Zeile
            // /haus [08.12.2026, B2] - die Hausmiete; der Rueckfall zu Tuerschild und Verwalter.
            if (hausBefehle != null) {
                angemeldet.addAll(verzeichnis.register(hausBefehle.haus(),
                        sprache.wort(BundSatz.BEFEHL_HAUS, Einsatz.keine()),
                        List.of()));
            }
            // /heirat [11.12.2026, B39] - Antrag, Trauung, Scheidung, gemeinsames Zuhause.
            if (heiratBefehle != null) {
                angemeldet.addAll(verzeichnis.register(heiratBefehle.heirat(),
                        sprache.wort(BundSatz.BEFEHL_HEIRAT, Einsatz.keine()),
                        List.of()));
            }
            // BAHN-B-BEFEHLE: neue Eintraege direkt UEBER dieser Zeile
            // /pferd [09.12.2026, C8] - das eigene Pferd rufen und heimschicken.
            if (pferdBefehle != null) {
                angemeldet.addAll(verzeichnis.register(pferdBefehle.pferd(),
                        sprache.wort(BundSatz.BEFEHL_PFERD, Einsatz.keine()),
                        List.of()));
            }
            // /mitglied [09.12.2026, C12] - der eigene Mitgliedsstand, Abzeichen und Tafel.
            if (mitgliedBefehle != null) {
                angemeldet.addAll(verzeichnis.register(mitgliedBefehle.mitglied(),
                        sprache.wort(BundSatz.BEFEHL_MITGLIED, Einsatz.keine()),
                        List.of()));
            }
            // BAHN-C-BEFEHLE: neue Eintraege direkt UEBER dieser Zeile
            // /zweitkonten [D40] - Konten mit gemeinsamer Adresse. Nur das Team.
            angemeldet.addAll(verzeichnis.register(new ZweitkontenBefehle(this::adressablage,
                            () -> wirtschaft.werte().zweitkonten(), sprache,
                            Spielername::kennungAuchAbwesend, Spielername::von,
                            () -> wirtschaft.werte().zeit().zone(), getLogger()).zweitkonten(),
                    sprache.wort(BundSatz.BEFEHL_ZWEITKONTEN, Einsatz.keine()),
                    List.of()));
            // BAHN-D-BEFEHLE: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E-BEFEHLE: neue Eintraege direkt UEBER dieser Zeile
            // /lockmittel [13.12.2026, Q45 G3] - der Rueckfall zum Lockmittel-Haendler. Werte
            // und Buch werden beim Gebrauch gefragt (richteGegnerEin baut sie spaeter).
            angemeldet.addAll(verzeichnis.register(
                    new LockmittelBefehle(() -> gegnerwerk == null ? de.freimarken.kern
                            .Gegnerwerte.AUS : gegnerwerk.werte(),
                            () -> gegnerwerk == null ? null : gegnerwerk.buch(), sprache,
                            getLogger()).lockmittel(),
                    sprache.wort(BundSatz.BEFEHL_LOCKMITTEL, Einsatz.keine()),
                    List.of()));
            // /ueberfall [R49b G49b] - der Rueckfall zur Seite Ueberfaelle beim Jaeger. Die
            // Seite entsteht erst in richteUeberfallEin und wird beim Gebrauch gefragt.
            angemeldet.addAll(verzeichnis.register(
                    new UeberfallBefehle(() -> ueberfallseite, sprache).ueberfall(),
                    sprache.wort(BundSatz.BEFEHL_UEBERFALL, Einsatz.keine()),
                    List.of()));
            // BAHN-Q45-BEFEHLE: neue Eintraege direkt UEBER dieser Zeile
            // /hochwald [13.12.2026, V45] - die Hochwald-Sicherung.
            if (hochwaldBefehle != null) {
                angemeldet.addAll(verzeichnis.register(hochwaldBefehle.hochwald(),
                        sprache.wort(BundSatz.BEFEHL_HOCHWALD, Einsatz.keine()),
                        List.of()));
            }
            // BAHN-V45-BEFEHLE: neue Eintraege direkt UEBER dieser Zeile
            // /frage [R56 J56] - die Auskunft. Immer angemeldet; ohne Auskunft oder bei
            // ki_assistent.an: false antwortet sie "geschlossen".
            angemeldet.addAll(verzeichnis.register(
                    new KiFrageBefehle(() -> kiauskunft, sprache).frage(),
                    sprache.wort(BundSatz.BEFEHL_FRAGE, Einsatz.keine()),
                    List.of()));
            // BAHN-J56-BEFEHLE: neue Eintraege direkt UEBER dieser Zeile

            // Diese Zeile ist nicht Zierde. /parzelle und /mark sind spielerpflichtig, und
            // auf der Konsole antwortet ein spielerpflichtiger Befehl wortgleich wie ein
            // Befehl, den es nicht gibt. Ohne diese Ausgabe laesst sich von aussen nicht
            // feststellen, ob die Anmeldung geklappt hat - und sie passiert hier, in einem
            // spaeteren Ereignis, nicht in onEnable, also beweist die Bereitmeldung es auch
            // nicht.
            getLogger().info("Befehle angemeldet: " + String.join(", ", angemeldet));
        });
    }

    /**
     * Der Baum von {@code /freimarken blockbuch} samt Rueckrollzweig.
     *
     * <p>HIER zusammengesetzt und nicht in {@link BlockBefehle}: Jene Klasse nimmt
     * acht Werte, und der Rueckrollzweig braucht vier weitere - die Rueckrollung,
     * die Grenzen, eine Uhr und das Protokoll. Eingehaengt wird mit
     * {@code .then(...)}, genau dem Muster, mit dem der Blockbuchzweig selbst in
     * den Baum von {@code /freimarken} kommt.
     *
     * <p>Beides entsteht im BEFEHLSEREIGNIS und nicht in {@code onEnable}: Die
     * Werte, die beide Zweige brauchen, stehen in Feldern, die
     * {@code richteBlockbuchEin} fuellt. Ein Feld fuer den fertigen Zweig waere
     * ein zweiter Ort, an dem er entstehen koennte.
     *
     * <p><b>Ein NEULADEN fasst diese Werte nicht an</b>, und das sagt Tafel 31cw:
     * Jener Leser laeuft nur beim Start, und die drei Rueckweggrenzen stehen darum
     * in {@code OHNE_NEULADEZEILE}. Wer sie aendert, startet neu - die Berichtszeile
     * des Lesers sagt es ausdruecklich.
     */
    private com.mojang.brigadier.builder.LiteralArgumentBuilder<
            io.papermc.paper.command.brigadier.CommandSourceStack> blockbuchzweig() {
        return BlockBefehle.ueberBukkit(blockbuchablage, blockbuchwerte,
                        wirtschaft, sprache, getLogger(), behaelterbuch).blockbuch()
                .then(new RueckrollBefehle(
                        Rueckrollung.ueberBukkit(blockbuchablage,
                                rueckweggrenzen, getServer(), getLogger()),
                        blockbuchwerte, sprache, uhr::instant, getLogger(),
                        new Truhenrueckweg(behaelterbuch,
                                Truhenrueckweg.ueberBukkit(getServer()), getLogger()),
                        Spielername::kennungAuchAbwesend)
                        .zurueck());
    }

    /**
     * Baut den Befehlsbaum von {@code /freimarken} - im Ereignis, nicht im onEnable.
     *
     * <p>Seit dem 06.11.2026 steht der Baum in {@link BundBefehle} und nicht mehr
     * hier, und der Grund ist eine Probe: Ein {@code JavaPlugin} laesst sich ohne
     * Paper-Klassenlader nicht bauen, also war {@code /freimarken} der einzige
     * Befehl, den keine Probe TIPPEN konnte. Alle sechs anderen Befehlsgruppen haben
     * laengst ihre eigene Klasse; dies war die letzte Ausnahme.
     *
     * <p><b>Was hierbleibt, sind die vier Verwaltungszweige.</b> Sie lesen die
     * laufende Welt, die Vorgenerierung und die Einstellungsdatei - also genau das,
     * was an diesem Plugin haengt - und gehen als Griffe hinein. Ihr Text ist
     * Betreibertext und bleibt im Programm; so sagt es auch der Kopf der
     * Sprachdatei.
     *
     * <p>Gerufen wird das erst im Lebenslauf-Ereignis {@code COMMANDS}, und darum
     * stehen {@code fluechtig}, {@code grenze} und {@code spielzeitBefehle} zu
     * diesem Zeitpunkt alle schon.
     */
    private BundBefehle bundBefehle() {
        // Eine EIGENE Anweisung und kein Argument mitten im Aufruf: So steht die
        // Reihenfolge der vier Angaben fuer sich, und GrenzeTest 31y kann sie
        // lesen, ohne an der ersten inneren Klammer haltzumachen.
        BundBefehle.Stand stand = new BundBefehle.Stand(
                getPluginMeta().getVersion(),
                String.valueOf(Runtime.version().feature()),
                getServer().getMinecraftVersion(), fluechtig);
        // Der Blockbuchzweig wird HIER gebaut und nicht in richteBlockbuchEin(): Jene
        // Methode laeuft in onEnable, dieser Aufruf im Befehlsereignis danach - und die
        // Werte, die der Zweig braucht, stehen im Feld blockbuchwerte. Ein Feld fuer den
        // fertigen Zweig waere ein zweiter Ort, an dem er entstehen koennte.
        return new BundBefehle(sprache, stand,
                wirtschaft, spielzeitBefehle.spielzeit(),
                blockbuchzweig(),
                new ChronikBefehle(chronikablage, wirtschaft, sprache, Spielername::von,
                        getLogger()).chronik(),
                (empfaenger, wer) -> zeigeWelt(empfaenger),
                (empfaenger, wer) -> zeigeVorgenerierung(empfaenger),
                this::neulade,
                (empfaenger, wer) -> zeigeMessstelle(empfaenger),
                this::bringeZurParzelle,
                geldzweig(),
                besitzzweig(),
                altfurtzweig(),
                freischaltzweig(),
                grenze.vonNummer(), grenze.bisNummer(), this::stelleFigurenNeu)
                .mitgliedEinhaengen(mitgliedszweig)
                // [R56 J56] freimarken ki-antwort - nur die Konsole.
                .kiAntwortEinhaengen(kiauskunft)
                // [24.12.2026] freimarken geschenk - nur die Konsole.
                .geschenkEinhaengen(geschenkbote)
                // [27.12.2026] freimarken bugreport - nur die Konsole.
                .fehlerEinhaengen(fehlerbote)
                .vorgabenEinhaengen(Vorgabeabgleich.zeigezweig(this),
                        Vorgabeabgleich.okzweig(this))
                // [F37] Das FELD beim Aufruf lesen: ohne Markstadt keine Parzellenbefehle.
                .bodenEinhaengen((an, wer, x, z, ok) -> {
                    ParzellenBefehle parzellen = befehle;
                    if (parzellen == null) {
                        Bodennachzug.nichtBereit(() -> sprache).tue(an, wer, x, z, ok);
                        return;
                    }
                    parzellen.bodenNachziehen(an, wer, x, z, ok);
                })
                // [R49 D] /freimarken spawner: die Werte beim Aufruf lesen.
                .spawnerEinhaengen(new Farmspawnerzweig(farmschutz::werte,
                        () -> sprache))
                .werkzeugEinhaengen(werkzeugzweig());
    }

    /**
     * Der Zweig von {@code /freimarken altfurt sichern} - Regel in {@link Altfurtaufbau},
     * Text hier.
     *
     * <p>Dieselbe Trennung wie bei {@link #geldzweig()} und {@link #besitzzweig()}: Was
     * gesichert wird und was ohne Bestaetigung unangetastet bleibt, entscheidet
     * {@code Altfurtaufbau.sichere} ueber die Naht - dort prueft es
     * {@code AltfurtaufbauTest} ohne Server. Hier steht nur, was der Betreiber liest.
     *
     * <p>Die Namen werden bei JEDER Vervollstaendigung neu gefragt: {@code neuladen}
     * tauscht das Verzeichnis aus, und eine beim Anmelden kopierte Liste zeigte danach
     * die alten Namen.
     */
    private BundBefehle.Altfurtzweig altfurtzweig() {
        return new BundBefehle.Altfurtzweig() {

            @Override
            public void sichere(Audience empfaenger, String wer, String bau,
                                boolean bestaetigt) {
                sichereAltfurt(empfaenger, wer, bau, bestaetigt);
            }

            @Override
            public List<String> namen(String angefangen) {
                return platzhalterbauten.vorschlaege(angefangen);
            }

            @Override
            public void hilfe(Audience empfaenger) {
                zeigeAltfurtHilfe(empfaenger);
            }
        };
    }

    /**
     * Die Antwort ohne Bauten [N48, Z47-Rest] - fuer Hilfe UND Sichern, ein Wortlaut. Der
     * Abschnitt bauten: steht ab Werk da, nur haeuser ist leer (47z); "kein Abschnitt" stimmte
     * darum nie.
     */
    static final String ALTFURT_OHNE_BAUTEN = "In der config.yml stehen unter "
            + Bautenliste.PFAD_HAEUSER + " keine Bauten - es gibt nichts zu sichern.";

    /** Die Benutzung von {@code /freimarken altfurt} - fuer jede unvollstaendige Form. */
    private void zeigeAltfurtHilfe(Audience empfaenger) {
        empfaenger.sendMessage(Component.text("Altfurt sichern", NamedTextColor.GOLD));
        empfaenger.sendMessage(Component.text("/freimarken altfurt sichern",
                        NamedTextColor.YELLOW)
                .append(Component.text(" - schreibt jeden Quader, der noch KEINE Datei"
                        + " hat, nach plugins/Freimarken/" + Strukturgriff.ORDNER + "/."
                        + " Beim naechsten Start wird er aus dieser Datei gesetzt.",
                        NamedTextColor.GRAY)));
        empfaenger.sendMessage(Component.text("/freimarken altfurt sichern <bau>",
                        NamedTextColor.YELLOW)
                .append(Component.text(" - nur diesen einen.", NamedTextColor.GRAY)));
        empfaenger.sendMessage(Component.text(
                        "/freimarken altfurt sichern <bau> bestaetigen",
                        NamedTextColor.YELLOW)
                .append(Component.text(" - ueberschreibt eine VORHANDENE Datei. Das ist"
                        + " der einzige Schritt hier, den nichts heilt: Eine ersetzte"
                        + " Handarbeit kommt nicht zurueck.", NamedTextColor.GRAY)));
        if (platzhalterbauten.leer()) {
            empfaenger.sendMessage(Component.text(ALTFURT_OHNE_BAUTEN, NamedTextColor.RED));
            return;
        }
        empfaenger.sendMessage(Component.text("Bauten in \"" + bautenwelt + "\": ",
                        NamedTextColor.GRAY)
                .append(Component.text(String.join(", ", platzhalterbauten.namen()),
                        NamedTextColor.AQUA)));
    }

    /**
     * Schreibt die Quader Altfurts in Strukturdateien und antwortet dem Betreiber.
     *
     * <p>Jeder Versuch steht im Serverprotokoll, mit Absender: Sichern ERSETZT Dateien,
     * und wer eine Handarbeit verliert, soll nachlesen koennen, wer sie ersetzt hat.
     */
    private void sichereAltfurt(Audience empfaenger, String wer, String name,
            boolean bestaetigt) {
        if (platzhalterbauten.leer()) {
            empfaenger.sendMessage(Component.text(ALTFURT_OHNE_BAUTEN, NamedTextColor.RED));
            return;
        }
        World welt = welten.get(bautenwelt);
        if (welt == null) {
            empfaenger.sendMessage(Component.text("Die Welt \"" + bautenwelt + "\" ist"
                    + " nicht geladen - aus einer Welt, die nicht da ist, laesst sich"
                    + " nichts sichern. Steht sie im Abschnitt welten:?",
                    NamedTextColor.RED));
            return;
        }
        Strukturgriff strukturen = new Strukturgriff.AufDerWelt(welt,
                getServer().getStructureManager(),
                new java.io.File(getDataFolder(), Strukturgriff.ORDNER));
        Altfurtaufbau.Sicherung raus = altfurtaufbau.sichere(platzhalterbauten,
                strukturen, name, bestaetigt);
        getLogger().info("altfurt sichern von " + wer + ": gesichert "
                + raus.gesichert() + ", schon da " + raus.schonDa() + ", Klagen "
                + raus.klagen().size()
                + (raus.unbekannt() == null ? "" : ", unbekannt " + raus.unbekannt()));

        empfaenger.sendMessage(Component.text("Altfurt sichern", NamedTextColor.GOLD));
        if (raus.unbekannt() != null) {
            empfaenger.sendMessage(Component.text("\"" + raus.unbekannt() + "\" ist kein"
                    + " Bau dieser Datei. Es gibt: ", NamedTextColor.RED)
                    .append(Component.text(String.join(", ", platzhalterbauten.namen()),
                            NamedTextColor.AQUA)));
            return;
        }
        if (!raus.gesichert().isEmpty()) {
            empfaenger.sendMessage(Component.text(raus.gesichert().size()
                            + " gesichert: ", NamedTextColor.GREEN)
                    .append(Component.text(String.join(", ", raus.gesichert()),
                            NamedTextColor.AQUA))
                    .append(Component.text(" - nach plugins/Freimarken/"
                            + Strukturgriff.ORDNER + "/. Beim naechsten Start wird jeder"
                            + " aus seiner Datei gesetzt, falls er fehlt.", NamedTextColor.GRAY)));
        }
        for (String name2 : raus.schonDa()) {
            empfaenger.sendMessage(Component.text(name2, NamedTextColor.YELLOW)
                    .append(Component.text(" hat schon eine Datei und bleibt"
                            + " unangetastet. Ueberschreiben: ", NamedTextColor.GRAY))
                    .append(Component.text("/freimarken altfurt sichern " + name2
                            + " bestaetigen", NamedTextColor.YELLOW)));
        }
        for (String klage : raus.klagen()) {
            empfaenger.sendMessage(Component.text(klage, NamedTextColor.RED));
        }
        if (raus.gesichert().isEmpty() && raus.klagen().isEmpty()
                && raus.schonDa().isEmpty()) {
            empfaenger.sendMessage(Component.text("Nichts zu sichern.",
                    NamedTextColor.GRAY));
        }
    }

    /**
     * Der Zweig von {@code /freimarken besitz} - Regel in {@link Betreiberbesitz},
     * Text hier.
     *
     * <p>Dieselbe Trennung wie bei {@link #geldzweig()}: Die Entscheidung steht in einer
     * Klasse ohne Bukkit und ohne Text, hier steht nur, was der Betreiber liest.
     *
     * <p><b>Der bisherige Eigentuemer steht als KENNUNG in der Antwort und im
     * Protokoll</b>, nicht als Name. Einen Namen gaebe es nur ueber einen zweiten Gang
     * zum Spielerzwischenspeicher, und der kennt nur, wer sich auf diesem Server je
     * angemeldet hat - bei einem Besitz aus einem Umzug steht dort nichts. Eine
     * Protokollzeile mit einer leeren Stelle waere schlechter als eine mit der Kennung:
     * Die Kennung ist der Schluessel, unter dem der Besitz tatsaechlich gefuehrt wird.
     */
    private BundBefehle.Besitzzweig besitzzweig() {
        return new BundBefehle.Besitzzweig() {

            @Override
            public void uebertrage(Audience empfaenger, String wer, int parzelleX,
                                   int parzelleZ, String anName) {
                if (nichtBereit(empfaenger)) {
                    return;
                }
                Betreiberbesitz.Ergebnis ergebnis;
                try {
                    ergebnis = Betreiberbesitz.uebertrage(buch, shopablage, shopfolge,
                            Spielername::kennungAuchAbwesend,
                            markstadt.key().asString(), parzelleX, parzelleZ, anName);
                } catch (RuntimeException stoerung) {
                    gescheitert(empfaenger, wer, "uebertragen", parzelleX, parzelleZ,
                            stoerung);
                    return;
                }
                getLogger().info("Besitz von Hand: " + wer + " uebertragen "
                        + parzelleX + "/" + parzelleZ + " von "
                        + (ergebnis.vorher() == null ? "niemand" : ergebnis.vorher())
                        + " an " + anName + ", Ausgang " + ergebnis.ausgang()
                        + (ergebnis.shops() == Betreiberbesitz.ZAHL_UNBEKANNT
                                ? ", Kistenshops NICHT umgeschrieben (Stoerung) - sie"
                                        + " gehoeren noch dem Vorbesitzer"
                                : ", Kistenshops gefolgt: " + ergebnis.shops()) + ".");
                empfaenger.sendMessage(antwort(ergebnis));
            }

            @Override
            public void gibFrei(Audience empfaenger, String wer, int parzelleX,
                                int parzelleZ) {
                if (nichtBereit(empfaenger)) {
                    return;
                }
                Betreiberbesitz.Ergebnis ergebnis;
                try {
                    ergebnis = Betreiberbesitz.gibFrei(buch,
                            Spielername::kennungAuchAbwesend,
                            markstadt.key().asString(), parzelleX, parzelleZ);
                } catch (RuntimeException stoerung) {
                    gescheitert(empfaenger, wer, "freigeben", parzelleX, parzelleZ,
                            stoerung);
                    return;
                }
                getLogger().info("Besitz von Hand: " + wer + " freigegeben "
                        + parzelleX + "/" + parzelleZ + ", bisher "
                        + (ergebnis.vorher() == null ? "niemand" : ergebnis.vorher())
                        + ", Ausgang " + ergebnis.ausgang() + ".");
                empfaenger.sendMessage(antwort(ergebnis));
            }

            @Override
            public void hilfe(Audience empfaenger) {
                empfaenger.sendMessage(Component.text(
                        "/freimarken besitz uebertragen <x> <z> <spieler> - ohne Geld"
                                + " und ohne Zustimmung; die Mitbauer des Vorbesitzers"
                                + " fallen weg, seine Kistenshops NICHT (sie haengen an"
                                + " der Schildkoordinate und sind danach fuer beide"
                                + " verschlossen).", NamedTextColor.GRAY));
                empfaenger.sendMessage(Component.text(
                        "/freimarken besitz freigeben <x> <z> bestaetigen - die Stelle"
                                + " wird wieder Bauland, ohne Rueckzahlung.",
                        NamedTextColor.GRAY));
            }

            /**
             * Ohne Markstadt gibt es keine Parzelle - und keine Zeile ins Leere.
             *
             * <p>Der Zweig ist von der KONSOLE erreichbar, und dort ist er womoeglich
             * das erste, was nach einem Start passiert. {@code markstadt} ist bis zum
             * Laden der Welt {@code null}, und ohne diese Frage waere die Antwort eine
             * NullPointerException im Serverprotokoll statt eines deutschen Satzes.
             */
            private boolean nichtBereit(Audience empfaenger) {
                if (markstadt != null && buch != null) {
                    return false;
                }
                empfaenger.sendMessage(Component.text(
                        "Die Markstadt ist noch nicht geladen - es ist nichts"
                                + " geaendert.", NamedTextColor.RED));
                return true;
            }

            private void gescheitert(Audience empfaenger, String wer, String was,
                                     int parzelleX, int parzelleZ,
                                     RuntimeException stoerung) {
                getLogger().log(Level.SEVERE, "Besitz von Hand GESCHEITERT: " + wer
                        + " wollte " + parzelleX + "/" + parzelleZ + " " + was
                        + " - die Ablage antwortet nicht.", stoerung);
                empfaenger.sendMessage(Component.text("Die Ablage antwortet nicht - es"
                        + " ist NICHTS geaendert. Der Grund steht im Serverprotokoll.",
                        NamedTextColor.RED));
            }

            private Component antwort(Betreiberbesitz.Ergebnis ergebnis) {
                String stelle = ergebnis.parzelleX() + "/" + ergebnis.parzelleZ();
                return switch (ergebnis.ausgang()) {
                    case UEBERTRAGEN -> Component.text("Parzelle " + stelle
                            + " gehoerte " + (ergebnis.vorher() == null ? "niemandem"
                                    : ergebnis.vorher())
                            + " und gehoert jetzt " + ergebnis.spieler() + " ("
                            + (ergebnis.haeltJetzt() == Betreiberbesitz.ZAHL_UNBEKANNT
                                    ? "wie viele er damit haelt, war nicht mehr"
                                            + " abzufragen"
                                    : "er haelt damit " + ergebnis.haeltJetzt()
                                            + " Parzellen")
                            + "). Gehoerte die Stelle zu einem Grundstueck, ist es ganz"
                            + " gewechselt. Die Rangobergrenze ist nicht geprueft"
                            + " worden, und Kistenshops wechseln NICHT mit - ein Shop"
                            + " des Vorbesitzers liegt danach auf fremdem Grund und ist"
                            + " fuer beide verschlossen.", NamedTextColor.GOLD);
                    case FREIGEGEBEN -> Component.text("Parzelle " + stelle + " ist"
                            + " wieder Bauland - bisher gehoerte sie "
                            + (ergebnis.vorher() == null ? "niemandem"
                                    : ergebnis.vorher()) + ".", NamedTextColor.GOLD);
                    case UNBEKANNTER_SPIELER -> Component.text("Den Namen "
                            + ergebnis.spieler() + " kennt dieser Server nicht - es ist"
                            + " nichts geaendert. Gross- und Kleinschreibung zaehlt.",
                            NamedTextColor.RED);
                    case KEIN_BESITZ -> Component.text("Bei " + stelle + " ist keine"
                            + " Parzelle - Weg, Mauer oder vor der Stadt.",
                            NamedTextColor.RED);
                    case NOCH_FREI -> Component.text("Parzelle " + stelle + " gehoert"
                            + " noch niemandem - es gibt nichts umzuschreiben.",
                            NamedTextColor.GRAY);
                    case TEIL_EINER_GRUPPE -> Component.text("Parzelle " + stelle
                            + " gehoert zu einem Grundstueck - freigeben laesst sich"
                            + " daraus kein einzelnes Feld, denn das loeschte das ganze"
                            + " Grundstueck. Uebertragen geht, dann wechselt es ganz.",
                            NamedTextColor.RED);
                    case SCHON_EIGENTUEMER -> Component.text(ergebnis.spieler()
                            + " ist schon Eigentuemer von " + stelle + " - es ist"
                            + " nichts geaendert.", NamedTextColor.GRAY);
                };
            }
        };
    }

    /**
     * Der Zweig von {@code /freimarken geld} - Regel in {@link Betreibergeld}, Text hier.
     *
     * <p>Dieselbe Trennung wie bei den vier Verwaltungszweigen: Die Entscheidung steht in
     * einer Klasse ohne Bukkit und ohne Text, damit jede Lage in einer Probe ohne Server
     * laeuft; hier steht nur, was der Betreiber liest, und das bleibt im Programm.
     *
     * <p>Die Antwort kommt aus einem Schalter-AUSDRUCK: Nur der muss vollstaendig sein.
     * Eine Anweisung ohne {@code default} liesse einen neuen Ausgang stumm durchfallen -
     * der Betreiber bekaeme dann gar keine Zeile und hielte die Buchung fuer erledigt.
     *
     * <p>Protokolliert wird JEDER Versuch, auch der abgewiesene: Bei Geld ist das keine
     * Formalie. Wer, wann, was, und was daraus wurde - das ist der Unterschied zwischen
     * "der Betreiber hat es korrigiert" und "mir fehlen 50.000 Mark".
     */
    private BundBefehle.Geldzweig geldzweig() {
        return new BundBefehle.Geldzweig() {

            @Override
            public void tue(Audience empfaenger, String wer, String spieler,
                            long betrag, Betreibergeld.Waehrung waehrung) {
                Betreibergeld.Ergebnis ergebnis;
                try {
                    // DIE EINZIGE Stelle im Haus, die beide Kassenfelder hat - darum
                    // waehlt sie hier und nicht in Betreibergeld. Ein Schalter-AUSDRUCK
                    // ohne default: Eine neue Waehrung wird vom Uebersetzer gefragt und
                    // faellt nicht stumm auf die Mark.
                    ergebnis = switch (waehrung) {
                        case MARK -> Betreibergeld.buche(kasse,
                                Spielername::kennungAuchAbwesend, spieler, betrag);
                        case GOLDMARK -> Betreibergeld.bucheGold(goldkasse,
                                Spielername::kennungAuchAbwesend, spieler, betrag);
                    };
                } catch (RuntimeException stoerung) {
                    getLogger().log(Level.SEVERE, "Geld von Hand GESCHEITERT: " + wer
                            + " wollte " + mitGeld(waehrung, betrag) + " fuer " + spieler
                            + " buchen - die Kasse antwortet nicht.", stoerung);
                    empfaenger.sendMessage(Component.text("Die Kasse antwortet nicht -"
                            + " es ist NICHTS gebucht. Der Grund steht im"
                            + " Serverprotokoll.", NamedTextColor.RED));
                    return;
                }
                getLogger().info("Geld von Hand: " + wer + " -> " + spieler + ", "
                        + mitGeld(waehrung, betrag) + ", Ausgang " + ergebnis.ausgang()
                        + ", Stand danach " + mitGeld(waehrung, ergebnis.stand()) + ".");
                empfaenger.sendMessage(switch (ergebnis.ausgang()) {
                    case GUTGESCHRIEBEN -> Component.text(ergebnis.spieler() + " hat "
                            + mitGeld(waehrung, ergebnis.betrag()) + " bekommen - Stand"
                            + " jetzt " + mitGeld(waehrung, ergebnis.stand()) + ".",
                            NamedTextColor.GOLD);
                    case ABGEZOGEN -> Component.text(ergebnis.spieler() + ": "
                            + mitGeld(waehrung, ergebnis.betrag()) + " abgezogen - Stand"
                            + " jetzt " + mitGeld(waehrung, ergebnis.stand()) + ".",
                            NamedTextColor.GOLD);
                    case UNBEKANNTER_SPIELER -> Component.text("Den Namen "
                            + ergebnis.spieler() + " kennt dieser Server nicht - es ist"
                            + " nichts gebucht. Gross- und Kleinschreibung zaehlt.",
                            NamedTextColor.RED);
                    case NICHTS_ZU_BUCHEN -> Component.text(mitGeld(waehrung, 0L)
                            + " ist keine Korrektur - nichts gebucht. Ein Minus zieht"
                            + " ab.", NamedTextColor.GRAY);
                    case NICHT_GEDECKT -> Component.text(ergebnis.spieler() + " hat"
                            + " keine " + mitGeld(waehrung, ergebnis.betrag())
                            + " (Stand " + mitGeld(waehrung, ergebnis.stand())
                            + ") - es ist nichts gebucht.", NamedTextColor.RED);
                });
            }

            @Override
            public void hilfe(Audience empfaenger, Betreibergeld.Waehrung waehrung) {
                empfaenger.sendMessage(Component.text(
                        "/freimarken " + waehrung.befehlswort() + " <spieler> <betrag>"
                                + " - ein Minus zieht ab, hoechstens "
                                + mitGeld(waehrung, waehrung.hoechstens())
                                + ". Die Buchung steht danach in "
                                + waehrung.verlaufsbefehl() + ".",
                        NamedTextColor.GRAY));
            }
        };
    }

    /**
     * Der Team-Zweig {@code /freimarken werkzeug geben|ersetzen} [08.12.2026, F5] - Regel in
     * {@link SchmiedBefehle#teamGib} und im Werkzeugbuch, Text dort; hier nur das Senden.
     * Gefunden wird nur ein ANWESENDER Spieler (genauer Name).
     */
    private BundBefehle.Werkzeugzweig werkzeugzweig() {
        return new BundBefehle.Werkzeugzweig() {

            @Override
            public void tue(Audience empfaenger, String wer, boolean ersetzen,
                            String spieler, String art) {
                SchmiedBefehle schmied = schmiedBefehle;
                antworte(empfaenger, schmied == null
                        ? "Der Schmied laeuft nicht - keine Spezialwerkzeuge."
                        : schmied.teamGib(getServer().getPlayerExact(spieler), spieler,
                                ersetzen ? de.freimarken.kern.Werkzeugbuch.Tat.ERSATZ
                                        : de.freimarken.kern.Werkzeugbuch.Tat.KAUF,
                                art, wer));
            }

            @Override
            public void hilfe(Audience empfaenger) {
                antworte(empfaenger, "/freimarken werkzeug geben|ersetzen <spieler> <art> -"
                        + " ohne Geld: geben legt das Stueck an (nur wenn keines da ist),"
                        + " ersetzen hebt die Generation (das alte erlischt). Der Spieler"
                        + " muss da sein und einen freien Platz haben.");
            }

            private void antworte(Audience empfaenger, String zeile) {
                empfaenger.sendMessage(Component.text(zeile, NamedTextColor.GRAY));
            }
        };
    }

    /**
     * Der Zweig von {@code /freimarken freischaltung} - Regel in {@link Freischaltung},
     * Text hier [Plan 12b.7].
     *
     * <p>Der Absender ist der MANAGER an der Konsole. Seine erste Zeile ist fest und
     * maschinenlesbar - {@code Freischaltung <bestellung>: <AUSGANG>} -, die zweite
     * erklaert sie dem, der das Protokoll liest. Ob der Befehl angekommen ist, liest
     * der Manager trotzdem aus der Tabelle freischaltungen: Er sieht die Konsole nur
     * eine Sekunde lang.
     *
     * <p>Protokolliert wird JEDER Versuch, wie bei {@link #geldzweig()}. Der Hash eines
     * Gutscheins steht in keiner Zeile.
     */
    private BundBefehle.Freischaltzweig freischaltzweig() {
        return new BundBefehle.Freischaltzweig() {

            @Override
            public void gold(Audience empfaenger, String wer, String bestellung,
                             String spieler, long goldmark) {
                Freischaltung.Ergebnis ergebnis;
                try {
                    ergebnis = Freischaltung.gold(freischaltablage, goldkasse, zug,
                            Spielername::istBekannt, bestellung, spieler, goldmark,
                            uhr.instant());
                } catch (RuntimeException | LinkageError stoerung) {
                    gestoert(empfaenger, wer, bestellung, stoerung);
                    return;
                }
                antworte(empfaenger, wer, "Gold fuer " + spieler, ergebnis);
            }

            @Override
            public void gutschein(Audience empfaenger, String wer, String bestellung,
                                  String codeHash, long goldmark) {
                Freischaltung.Ergebnis ergebnis;
                try {
                    ergebnis = Freischaltung.gutschein(freischaltablage, bestellung,
                            codeHash, goldmark, uhr.instant());
                } catch (RuntimeException | LinkageError stoerung) {
                    gestoert(empfaenger, wer, bestellung, stoerung);
                    return;
                }
                antworte(empfaenger, wer, "Gutschein", ergebnis);
            }

            @Override
            public void hilfe(Audience empfaenger) {
                empfaenger.sendMessage(Component.text("/freimarken freischaltung gold"
                        + " <bestellung> <spieler-uuid> <goldmark> oder /freimarken"
                        + " freischaltung gutschein <bestellung> <sha256hex> <goldmark>"
                        + " - nur von der Konsole, gesendet vom Manager nach der"
                        + " bestaetigten Zahlung, hoechstens "
                        + mitGeld(Betreibergeld.Waehrung.GOLDMARK,
                                Betreibergeld.HOECHSTENS_GOLD) + ".",
                        NamedTextColor.GRAY));
            }

            @Override
            public void nurKonsole(Audience empfaenger) {
                empfaenger.sendMessage(Component.text("/freimarken freischaltung geht"
                        + " nur von der Konsole - der Manager sendet es nach der"
                        + " bestaetigten Zahlung. Im Spiel schaltet niemand frei.",
                        NamedTextColor.RED));
            }

            /**
             * Der Zug ging nicht durch - nichts geschrieben, nichts gebucht.
             *
             * <p>Auch ein {@code LinkageError} (eine Klasse, die nach einem Austausch
             * der Jar nicht mehr zu laden ist) kommt hierher und nicht aus dem Befehl
             * heraus - wie bei {@code /gutschein}: Der Manager liest eine Antwort, und
             * im Protokoll steht die Bestellung neben dem Stapel.
             */
            private void gestoert(Audience empfaenger, String wer, String bestellung,
                                  Throwable stoerung) {
                getLogger().log(Level.SEVERE, "Freischaltung GESCHEITERT: " + wer
                        + " wollte " + bestellung + " freischalten - die Ablage antwortet"
                        + " nicht. Es ist NICHTS freigeschaltet und nichts gebucht.",
                        stoerung);
                empfaenger.sendMessage(Component.text("Freischaltung " + bestellung
                        + ": GESTOERT - es ist NICHTS freigeschaltet und nichts gebucht."
                        + " Der Grund steht im Serverprotokoll.", NamedTextColor.RED));
            }

            private void antworte(Audience empfaenger, String wer, String was,
                                  Freischaltung.Ergebnis ergebnis) {
                String kopf = "Freischaltung " + ergebnis.bestellung() + ": "
                        + ergebnis.ausgang();
                String betrag = mitGeld(Betreibergeld.Waehrung.GOLDMARK,
                        ergebnis.goldmark());
                getLogger().info(kopf + " (" + wer + ", " + was + ", " + betrag + ").");
                empfaenger.sendMessage(Component.text(kopf,
                        ergebnis.ausgang() == Freischaltung.Ausgang.FREIGESCHALTET
                                ? NamedTextColor.GOLD : NamedTextColor.RED));
                empfaenger.sendMessage(Component.text(switch (ergebnis.ausgang()) {
                    case FREIGESCHALTET -> was + ": " + betrag + " - erledigt.";
                    case SCHON_FREIGESCHALTET -> "Diese Bestellung hat schon einen"
                            + " Beleg - es ist nichts geschrieben und nichts gebucht.";
                    case UNGUELTIGE_BESTELLUNG -> "Keine Bestellnummer der Spielerseite"
                            + " (FM- und acht Zeichen) - es ist nichts geschrieben.";
                    case UNGUELTIGE_ANGABE -> "Die Kennung (UUID mit Strichen) oder der"
                            + " Hash (64 Zeichen 0-9 und a-f) hat nicht die verlangte"
                            + " Form - es ist nichts geschrieben.";
                    case UNBEKANNTER_SPIELER -> "Diese Kennung hat nie auf diesem Server"
                            + " gespielt - es ist nichts geschrieben und nichts gebucht.";
                }, NamedTextColor.GRAY));
            }
        };
    }

    /**
     * Ein Geldbetrag fuer den BETREIBER - das Wort an EINER Stelle.
     *
     * <p>Was ein SPIELER liest, holt sein Geldwort aus {@code waehrung.betrag} in der
     * Sprachdatei; {@code VorlageTest} 10e haelt das fest und verlangt, dass jede Stelle
     * im Programm, die "Mark" selbst schreibt, dort aufgeschrieben ist. Die Zeilen von
     * {@code /freimarken geld} gehen an den Betreiber und bleiben darum im Programm -
     * aber sie brauchen das Wort elfmal. Ueber diesen Helfer steht es einmal da, und die
     * Tafel bleibt lesbar.
     */
    private static String mitGeld(Betreibergeld.Waehrung waehrung, long betrag) {
        return switch (waehrung) {
            case MARK -> betrag + " Mark";
            case GOLDMARK -> betrag + " Goldmark";
        };
    }

    /**
     * Liest die Einstellungsdatei neu und tauscht aus, was im Betrieb austauschbar ist.
     *
     * <p>ALLES ODER NICHTS: Ist nur eine Zeile unbrauchbar, wird gar nichts uebernommen.
     * Eine halb uebernommene Preisliste ist der schlechteste Zustand - dann gelten Zahlen
     * aus zwei Staenden gegeneinander, und niemand kann sagen, welcher Preis gerade gilt.
     *
     * <p>Es wird NICHTS neu gebaut: kein Zuhoerer, kein Zeitgeber, kein Befehl, keine
     * Verbindung - nur der Inhalt einer Zelle getauscht. Deshalb gibt es auch nichts
     * abzumelden, und nichts kann doppelt dastehen. Das ist der belegte Fehler eines
     * Neuladens, das Objekte neu baut.
     *
     * <p>Der Block "nicht angefasst" steht am Ende JEDER Antwort, auch wenn sich nichts
     * geaendert hat. Er ist das Gegenmittel gegen das haeufigste Fehlerbild eines
     * Neuladens: Der Befehl meldet Erfolg, und ein Teil wirkt erst nach dem Neustart.
     */
    private void neulade(Audience empfaenger, String wer) {
        // ZWEI Bloecke, jeder fuer sich alles-oder-nichts: Eine Klage in der Sprache darf
        // eine Preisaenderung nicht blockieren, und umgekehrt. Vorher kehrte diese Methode
        // bei einer unbrauchbaren Wirtschaftszeile zurueck - stuende der Sprachteil
        // darunter, waere eine getippte Sprachzeile von einem Preisvertipper mitgerissen
        // worden, der sie nicht betrifft.
        wirtschaftAntwort(empfaenger, wer);
        sprachAntwort(empfaenger, wer);
        // ERST NACH BEIDEN: Ein neuer Posten kommt mit der Wirtschaft, seine Zeile mit der
        // Sprache - ob sie zusammenpassen, ist erst jetzt zu sagen. Derselbe Stand auf
        // einem zweiten Weg: Beim Start fragt onEnable dasselbe, und ohne diese Zeile sagte
        // es nach einem Neuladen niemand bis zum naechsten Neustart - und am Namen eines
        // Spielers stuende ein Pfad.
        nennePostenOhneWort(empfaenger);
        // Dieselbe Folge fuer angelegte Posten, die die Datei nicht mehr so kennt - und
        // danach die Anzeige am Namen, mit den neuen Posten, Saetzen und Schaltern. Ohne
        // diese Zeile truege jeder Anwesende bis zum naechsten Beitritt den alten Stand.
        nenneVerwaisteKosmetik(empfaenger);
        zeigeKosmetikAllen();
        // Und die Karte der Freistaedte [K7], ERZWUNGEN: Ein Neuladen kann Saetze, Farben,
        // Deckkraft und den Schalter an geaendert haben. Der Lauf faengt seine Fehler
        // selbst - ein Neuladen scheitert nie an der Karte.
        if (kartenlauf != null) {
            kartenlauf.jetzt(true);
        }
        // Die Tafel der Berufsstufen [J1-Rest]: Preise und Lohn sind neuladbar.
        if (meisteraushang != null) {
            meisteraushang.stelle();
        }
    }

    /**
     * Der Sprachteil der Antwort auf {@code /freimarken neuladen}.
     *
     * <p>Gebaut wird sie in {@link Sprachstand#antwort} - ohne {@code Player} und ohne
     * Server, damit eine Probe nachsehen kann, WAS in der Antwort steht, und nicht bloss,
     * dass etwas geschieht. Dasselbe Muster macht
     * {@code SpielzeitBefehle.sende(Audience, String, List)} (:194-200) schon vor.
     */
    private void sprachAntwort(Audience empfaenger, String wer) {
        var gelesen = lieseSprache();
        gelesen.klagen().forEach(klage ->
                getLogger().severe("neuladen von " + wer + " abgelehnt: " + klage));
        gelesen.bericht().forEach(zeile ->
                getLogger().info("neuladen von " + wer + ": " + zeile));
        sprachstand.antwort(gelesen).forEach(empfaenger::sendMessage);
    }

    /** Der Wirtschaftsteil - unveraendert, nur in eine eigene Methode gezogen. */
    private void wirtschaftAntwort(Audience empfaenger, String wer) {
        // reloadConfig legt ein NEUES FileConfiguration-Objekt von der Platte an. Genau
        // deshalb haelt dieses Plugin nirgends ein Config-Feld: Es wuerde danach auf die
        // verworfene Instanz zeigen. Angefasst wird die Datei an genau zwei Stellen -
        // hier und in onEnable.
        // Zuerst die Datei selbst: reloadConfig() verschluckt einen Parse-Fehler und
        // liefert danach die Vorgaben aus der Jar. Ohne diesen Blick waere ein Tabulator
        // in der Datei ein gruenes "Uebernommen: grundpreis 200000 -> 25000" - ohne eine
        // einzige Klage, weil jeder Pfad einen gueltigen Wert liest.
        String lesefehler = Wirtschaftsliste.lesefehler(getDataFolder());
        if (lesefehler != null) {
            lehneAb(empfaenger, wer, List.of(lesefehler));
            return;
        }
        reloadConfig();
        // Das LAUFENDE Verzeichnis und nicht das der Datei: Gegen die Datei geprueft
        // ginge hoechstens-grundberufe: 7 durch, sobald die Datei sieben Berufe nennt -
        // der laufende Server kennt sechs, und der siebte Platz ist nie fuellbar.
        var gelesen = lieseWirtschaft();

        if (!gelesen.klagen().isEmpty()) {
            lehneAb(empfaenger, wer, gelesen.klagen());
            return;
        }

        String marktregeln = wirtschaft.werte().markt().regelkennung();
        var uebernahme = wirtschaft.uebernimm(gelesen.werte());
        if (shopwache != null
                && !marktregeln.equals(wirtschaft.werte().markt().regelkennung())) {
            // Neue Preisliste oder Freigabe [Nutzer 26.12.2026]: Die Schilder am Markt
            // stellen sich im naechsten Takt um - ohne Neustart.
            planeBundeinlesung(shopwache::leseStartlauf, shopwache::raeumeAlteBundshops);
        }
        // Die Bahnen [08.12.2026, R0]: dieselbe frisch gelesene Datei, nach der Wirtschaft.
        // Bahn A nennt geaenderte Wappenwerte mit [09.12.2026, A4 Block 0].
        List<String> geaendert = new java.util.ArrayList<>(uebernahme.geaendert());
        geaendert.addAll(uebernimmBahnA(getConfig()));
        geaendert.addAll(uebernimmBahnB(getConfig()));
        geaendert.addAll(uebernimmBahnC(getConfig()));
        geaendert.addAll(uebernimmBahnD(getConfig()));
        geaendert.addAll(uebernimmBahnE(getConfig()));
        geaendert.addAll(uebernimmAuktion(getConfig())); // BAHN-H44 [H44b]
        geaendert.addAll(uebernimmSeehandel(getConfig()));
        // [Q45] gegner.yml - eigene Datei, frisch gelesen.
        geaendert.addAll(gegnerwerk == null ? List.of() : gegnerwerk.neuladen());
        geaendert.addAll(uebernimmHochwald(getConfig()));
        geaendert.addAll(uebernimmChunkgrenze(getConfig(), false));
        geaendert.addAll(uebernimmHilfe(getConfig()));
        geaendert.addAll(uebernimmKiAssistent(getConfig())); // [R56 J56]
        geaendert.addAll(uebernimmRunde49(getConfig())); // Runde 49 [N49]
        geaendert.addAll(Blockbuchstand.hinweis(blockbuchstart, getConfig())); // [R50 G50]
        if (geaendert.isEmpty()) {
            empfaenger.sendMessage(Component.text(
                    "Gelesen - an den Wirtschaftswerten hat sich nichts geaendert.",
                    NamedTextColor.GRAY));
        } else {
            empfaenger.sendMessage(Component.text("Uebernommen:", NamedTextColor.GREEN));
            for (String zeile : geaendert) {
                empfaenger.sendMessage(Component.text("  " + zeile, NamedTextColor.GREEN));
                getLogger().info("neuladen von " + wer + ": " + zeile);
            }
        }
        // Der Vorgabe-Abgleich [09.12.2026, F7]: ein Hinweis wie die anderen im Bericht.
        List<String> bericht = new java.util.ArrayList<>(gelesen.bericht());
        vorgabeluecken().ifPresent(bericht::add);
        if (marktregeln.equals(wirtschaft.werte().markt().regelkennung())) {
            bericht.addAll(arbeitsbericht());
        } else {
            bericht.add("Bundesmarkt: neue Regeln - die Ankaufschilder am Markt stellen sich"
                    + " gleich um, das Ergebnis steht im Protokoll.");
        }
        bericht.addAll(berichtRunde49()); // Runde 49 [N49]
        // [Q45] Die Gegner: Umfang und Obergrenze neuen Geldes - auch beim Neuladen.
        if (gegnerwerk != null) {
            bericht.addAll(de.freimarken.kern.Gegnerleser.bericht(gegnerwerk.werte()));
            // [Y47] Welten ohne geladene Welt, Beute im Bundesmarkt-Ankauf.
            bericht.addAll(gegnerwerk.umfeld());
        }
        for (String zeile : bericht) {
            empfaenger.sendMessage(Component.text("  " + zeile, NamedTextColor.DARK_GRAY));
            getLogger().info("neuladen von " + wer + ": " + zeile);
        }
        nenneNichtAngefasst(empfaenger, uebernahme.nichtAngefasst());
    }

    /**
     * Die Antwort, wenn nichts uebernommen wird - fuer jeden Grund dieselbe.
     *
     * <p>Zwei Gruende fuehren hierher: eine unlesbare Datei und eine unbrauchbare Zeile.
     * Beide enden gleich, und genau deshalb steht die Antwort an einer Stelle: Sie nennt
     * den Grund, dann was unveraendert weiter gilt, dann was ein Neuladen ohnehin nicht
     * anfasst. Ein Betreiber, der einen Preis nicht wiederfindet, soll nicht raten
     * muessen, welcher Stand gerade gilt.
     */
    private void lehneAb(Audience empfaenger, String wer, List<String> gruende) {
        empfaenger.sendMessage(Component.text("Nichts uebernommen - " + gruende.size()
                + " Zeile(n) stimmen nicht:", NamedTextColor.RED));
        for (String grund : gruende) {
            empfaenger.sendMessage(Component.text("  " + grund, NamedTextColor.RED));
            getLogger().severe("neuladen von " + wer + " abgelehnt: " + grund);
        }
        empfaenger.sendMessage(Component.text("Es gilt unveraendert weiter: "
                + wirtschaft.werte().preise().alsText(VIER_STUFEN), NamedTextColor.GRAY));
        nenneNichtAngefasst(empfaenger, wirtschaft.nichtAngefasst(null));
    }

    /** Wie viele Preisstufen eine Antwort im Klartext nennt. */
    private static final int VIER_STUFEN = 4;

    /**
     * Was die Messstelle gerade sieht - der Bericht aus Teil G.
     *
     * <p>Die Haelfte von Teil G, die "Erkennung" heisst: Die andere Haelfte ist die zweite
     * Zahl in {@code /playtime}. Hier steht, WARUM sie so aussieht, wie sie aussieht - je
     * anwesender Spieler die Lebenszeichen des laufenden Taktschlages.
     *
     * <p>Diese Zeilen bleiben im PROGRAMM und nicht in der Sprachdatei, wie die anderen
     * Verwaltungszweige von {@code /freimarken}: Sie gehen an einen Betreiber mit dem
     * Recht und nie an einen Spieler.
     *
     * <p>Das BEWEGEN fehlt in jeder Spielerzeile, und der Satz sagt es: Es entsteht erst
     * beim Abrechnen des Schlages aus dem Abstand zweier Orte. Eine Zeile, die es stumm
     * wegliesse, behauptete "dieser Spieler hat sich nicht bewegt" - und das weiss diese
     * Stelle nicht.
     */
    private void zeigeMessstelle(Audience empfaenger) {
        Messwerte werte = wirtschaft.werte().messung();
        empfaenger.sendMessage(Component.text("Messstelle: " + werte.verlangteArten()
                + " von " + werte.arten().size() + " Arten machen einen Taktschlag"
                + " taetig, Bewegen ab " + werte.mindestStrecke() + " Bloecken.",
                NamedTextColor.GRAY));
        empfaenger.sendMessage(Component.text("  Es zaehlen: "
                + Messliste.nenne(werte.arten()) + ". Gemessen wird neben der"
                + " Anwesenheit und greift in nichts ein.", NamedTextColor.DARK_GRAY));
        if (messstelle == null) {
            // Erreichbar: Der Befehlsbaum steht, bevor richteSpielzeitEin gelaufen ist,
            // wenn eine eingetragene Datenbank fehlt und der Start abbricht.
            empfaenger.sendMessage(Component.text("  Die Messstelle laeuft nicht - der"
                    + " Start ist nicht bis zum Spielzeittakt gekommen.",
                    NamedTextColor.RED));
            return;
        }
        var anwesende = getServer().getOnlinePlayers();
        if (anwesende.isEmpty()) {
            empfaenger.sendMessage(Component.text("  Niemand ist anwesend.",
                    NamedTextColor.DARK_GRAY));
            return;
        }
        for (Player spieler : anwesende) {
            var gegeben = messstelle.bericht(spieler.getUniqueId());
            empfaenger.sendMessage(Component.text("  " + spieler.getName() + ": "
                    + messstelle.zaehlendeBisher(spieler.getUniqueId()) + " von "
                    + werte.verlangteArten() + " im laufenden Schlag"
                    + (gegeben.isEmpty() ? " - noch nichts"
                            : " - " + Messliste.nenne(gegeben)),
                    NamedTextColor.DARK_GRAY));
        }
        empfaenger.sendMessage(Component.text("  Das Bewegen steht hier nicht: Es"
                + " entsteht erst beim Abrechnen des Schlages aus dem Abstand zweier"
                + " Orte, kann also jede dieser Zahlen noch um eins erhoehen.",
                NamedTextColor.DARK_GRAY));
    }

    /**
     * Was ein Neuladen ausdruecklich NICHT anfasst - mit einem Grund je Gruppe.
     *
     * <p>Hier stehen die Gruppen, die das Plugin kennt und der {@link Wirtschaftsstand}
     * nicht: Zugangsdaten, Welten und die Zahlen, die im Programm bleiben. Jede Zeile
     * nennt, was GILT - nicht, was in der Datei steht. Genau dort sitzt das
     * gefaehrlichste Missverstaendnis: Ein Betreiber traegt die Datenbank nach und
     * erwartet, dass sie greift.
     */
    private void nenneNichtAngefasst(Audience empfaenger, List<String> ausDemStand) {
        empfaenger.sendMessage(Component.text("Nur beim Start gelesen - das aendert kein"
                + " Neuladen:", NamedTextColor.GRAY));
        for (String zeile : ausDemStand) {
            empfaenger.sendMessage(Component.text("  " + zeile, NamedTextColor.DARK_GRAY));
        }
        empfaenger.sendMessage(Component.text("  Ablage "
                + (fluechtig ? "FLUECHTIG - datenbank.url wird nur beim Start gelesen,"
                        + " eine nachgetragene Datenbank greift erst nach einem Neustart"
                        : "MariaDB - an der Verbindung haengen Lager, Kasse und Besitzbuch"),
                NamedTextColor.DARK_GRAY));
        empfaenger.sendMessage(Component.text("  welten: " + welten.size()
                + " geladen, Markstadt " + (long) grenze.kante() + " Bloecke, Parzellen "
                + grenze.bereichText() + " - Welten entstehen einmal,"
                + " und die Zahlenbereiche von /freimarken parzelle stecken im"
                + " Befehlsbaum", NamedTextColor.DARK_GRAY));
        empfaenger.sendMessage(Component.text("  laeden: "
                + ladenverzeichnis.anzahl() + " Einheiten in " + ladenwelt
                + " - ein Neuladen verschiebt keinen Laden, sonst stuende die Truhe eines"
                + " Mieters ploetzlich beim Nachbarn", NamedTextColor.DARK_GRAY));
        empfaenger.sendMessage(Component.text("  reisen.ankunftswelt - setzt die"
                + " Respawn-Welt dauerhaft in der level.dat der Hauptwelt",
                NamedTextColor.DARK_GRAY));
        // Der Spielzeittakt ist der eine wiederkehrende Zeitgeber des Plugins. Die beiden
        // Zeilen zu zeit.zone und zeit.takt-sekunden kommen aus dem Wirtschaftsstand; was
        // der nicht weiss, ist, dass hier ein Zeitgeber steht. Ein Neuladen fasst ihn
        // ausdruecklich NICHT an - sonst liefen nach zwei Neuladen drei davon.
        empfaenger.sendMessage(Component.text("  Der Spielzeittakt steht seit dem Start -"
                + " ein Neuladen stellt ihn nicht neu, sonst schriebe dieselbe Spielzeit"
                + " mehrfach", NamedTextColor.DARK_GRAY));
        empfaenger.sendMessage(Component.text("  Im Programm, mit Begruendung:"
                + " Parzellengroesse " + plan.parzellenBreite() + " x " + plan.parzellenTiefe()
                + ", Wegbreite " + plan.wegBreite() + " (Rasterstempel der Welt - aendert sich"
                + " nie unter verkauften Parzellen)"
                + ", Bodenhoehe " + Stadtboden.BODEN + " (daran haengen der Generator und"
                + " die bestehenden Daten), Deckel der Verdopplung "
                + Preisstaffel.MAX_VERDOPPLUNGEN + " (Arithmetik gegen den Ueberlauf)",
                NamedTextColor.DARK_GRAY));
    }

    /**
     * [43d] Welches Raster die Markstadt hat - VOR dem Weltenbau, weil der Generator es
     * kennen muss, bevor der erste Chunk entsteht. Die Regel steht in {@link Rasterwahl}.
     *
     * <p>Der Ordner wird hier VORHERGESAGT (Hauptwelt/dimensions/freimarken/&lt;welt&gt;, wie
     * Paper ab 26.1 und der Manager ihn fuehren); {@link #schreibeRasterstempel} vergleicht
     * nach dem Laden mit dem echten Ordner und klagt, wenn die Vorhersage nicht stimmt.
     */
    private void richteRasterEin() {
        Rasterplan ausEinstellung = rasterAusEinstellung();
        // Der Ordner nach DER Regel (Rasterwahl.weltordner), die auch der Manager nimmt:
        // Weltcontainer + level-name aus server.properties - nicht die Hauptwelt, deren
        // Ordnerangabe sich mit Paper aendern kann.
        java.io.File ordner = Rasterwahl.weltordner(getServer().getWorldContainer().toPath(),
                levelName(), MARKSTADT).toFile();
        try {
            rasterParzellenVergeben = !lager.besitzIn(weltschluessel(MARKSTADT),
                    de.freimarken.kern.Art.PARZELLE).isEmpty();
        } catch (RuntimeException e) {
            getLogger().warning("Rasterwahl: Parzellen der Markstadt nicht lesbar ("
                    + e.getMessage() + ") - ohne die Datenbank als Zeugin.");
        }
        rasterOrdnerVorher = ordner;
        java.io.File datei = new java.io.File(ordner, Rasterwahl.STEMPEL_DATEI);
        Rasterplan stempel = null;
        if (datei.isFile()) {
            try {
                stempel = Rasterplan.ausText(java.nio.file.Files.readString(datei.toPath()));
            } catch (java.io.IOException | IllegalArgumentException e) {
                // Nicht ueberschreiben: Ein kaputter Stempel kann zu einer Welt mit neuem
                // Raster gehoeren. Wer ihn mit dem alten ueberschriebe, machte den Irrtum
                // dauerhaft. Der Betreiber stellt ihn von Hand richtig.
                rasterStempelKaputt = true;
                getLogger().severe("Rasterstempel " + datei.getName() + " der Markstadt"
                        + " unlesbar (" + e.getMessage() + ") - es gilt das alte Raster "
                        + Rasterplan.alt().alsText() + ", der Stempel bleibt unangetastet."
                        + " Bitte von Hand pruefen und richtigstellen (etwa 24x32x7).");
            }
        }
        rasterWeltWarDa = ordner.isDirectory();
        rasterwahl = Rasterwahl.waehle(MARKSTADT, ausEinstellung, rasterWeltWarDa, stempel,
                rasterParzellenVergeben);
        if (rasterwahl.klage() != null) {
            getLogger().severe(rasterwahl.klage());
        }
        plan = rasterwahl.plan();
        generator = new MarkstadtGenerator(plan);
        getLogger().info("Raster der Markstadt: " + plan.alsText() + " (Breite x Tiefe x Weg)");
    }

    /** level-name aus server.properties im Serverordner, wie im Manager; sonst "world". */
    private String levelName() {
        java.io.File datei = new java.io.File("server.properties");
        if (datei.isFile()) {
            java.util.Properties werte = new java.util.Properties();
            try (var leser = java.nio.file.Files.newBufferedReader(datei.toPath(),
                    java.nio.charset.StandardCharsets.ISO_8859_1)) {
                werte.load(leser);
                return werte.getProperty("level-name", "world");
            } catch (java.io.IOException e) {
                getLogger().warning("server.properties unlesbar (" + e.getMessage()
                        + ") - level-name gilt als world.");
            }
        }
        return "world";
    }

    /** Das Raster aus welten.markstadt.raster - fehlt es oder ist es kaputt, die Vorgabe. */
    private Rasterplan rasterAusEinstellung() {
        String pfad = "welten." + MARKSTADT + ".raster";
        // Der Pfad als Zeichenkette (Leserfang BahnF11). BEIM UMBENENNEN DER WELT mitziehen.
        org.bukkit.configuration.ConfigurationSection teil =
                getConfig().getConfigurationSection("welten.markstadt.raster");
        if (teil == null) {
            getLogger().warning(pfad + " fehlt - es gilt die Vorgabe "
                    + Rasterplan.vorgabe().alsText() + ".");
            return Rasterplan.vorgabe();
        }
        int breite = teil.getInt("parzelle-breite", Rasterplan.VORGABE_BREITE);
        int tiefe = teil.getInt("parzelle-tiefe", Rasterplan.VORGABE_TIEFE);
        int weg = teil.getInt("weg", Rasterplan.VORGABE_WEG);
        if (breite > 256 || tiefe > 256 || weg > 32) {
            getLogger().severe(pfad + ": " + breite + "x" + tiefe + "x" + weg + " ist zu gross"
                    + " (hoechstens 256 x 256, Weg 32) - es gilt die Vorgabe "
                    + Rasterplan.vorgabe().alsText() + ".");
            return Rasterplan.vorgabe();
        }
        try {
            return new Rasterplan(breite, tiefe, weg);
        } catch (IllegalArgumentException e) {
            getLogger().severe(pfad + ": " + e.getMessage() + " - es gilt die Vorgabe "
                    + Rasterplan.vorgabe().alsText() + ".");
            return Rasterplan.vorgabe();
        }
    }

    /**
     * Schreibt den Rasterstempel - an DIE Stelle, an der {@link #richteRasterEin} ihn
     * gesucht hat und an der auch der Manager ihn liest (eine Stelle, ein Pfad).
     *
     * <p>Entschieden wird nach dem eigenen Vorher/Nachher, nicht nach Bukkits Ordnerangabe:
     * <ul>
     *   <li>Vorher kein Ordner, jetzt einer: Dieser Lauf hat die Welt mit {@code plan}
     *       erzeugt - Stempel schreiben.</li>
     *   <li>Vorher und nachher kein Ordner, Bukkit meldet die Welt aber als neu: Sie ist
     *       eben mit {@code plan} entstanden und nur noch nicht gespeichert - Ordner
     *       anlegen, Stempel schreiben. Ohne Stempel hielten Plugin und Manager sie beim
     *       naechsten Start fuer eine alte 64er-Welt.</li>
     *   <li>Vorher und nachher kein Ordner und NICHT neu: Die Welt liegt woanders, die
     *       Pfadannahme stimmt nicht - laut klagen, nichts schreiben.</li>
     *   <li>Vorher da: nur nachtragen, wenn Rasterwahl es verlangt (alte Welt ohne
     *       Stempel); ein unlesbarer Stempel wird nie ueberschrieben.</li>
     * </ul>
     */
    private void schreibeRasterstempel(World welt, boolean neu) {
        java.io.File ordner = rasterOrdnerVorher;
        try {
            if (!welt.getWorldFolder().getCanonicalFile().equals(ordner.getCanonicalFile())) {
                getLogger().info("Rasterstempel: Bukkit nennt fuer die Markstadt den Ordner "
                        + welt.getWorldFolder().getPath() + ", der Stempel liegt in "
                        + ordner.getPath() + ".");
            }
        } catch (java.io.IOException e) {
            // nur eine Protokollzeile
        }
        // Die zweite Quelle wandert mit der Welt (PersistentDataContainer): Fehlt die
        // Stempeldatei nach einer Wiederherstellung, verraet die Welt ihr Raster selbst.
        NamespacedKey schluessel = new NamespacedKey(this, "raster");
        var behaelter = welt.getPersistentDataContainer();
        String ausWelt = behaelter.get(schluessel,
                org.bukkit.persistence.PersistentDataType.STRING);
        Rasterwahl.Nachlauf nach = Rasterwahl.nachDemLaden(rasterwahl, rasterWeltWarDa,
                ordner.isDirectory(), neu, rasterStempelKaputt, ausWelt,
                rasterParzellenVergeben);
        if (nach.sperre() != null) {
            sperreParzellen("Rasterstempel: " + nach.sperre());
            return;
        }
        if (nach.weltSchreiben()) {
            behaelter.set(schluessel, org.bukkit.persistence.PersistentDataType.STRING,
                    plan.alsText());
        }
        if (!nach.stempelSchreiben()) {
            return;
        }
        try {
            java.nio.file.Files.createDirectories(ordner.toPath());
            java.nio.file.Files.writeString(new java.io.File(ordner, Rasterwahl.STEMPEL_DATEI)
                    .toPath(), plan.alsText() + "\n");
            getLogger().info("Rasterstempel " + plan.alsText() + " in die Markstadt geschrieben.");
        } catch (java.io.IOException e) {
            // Nicht nur klagen: Ohne Stempel hielte der naechste Start die Welt fuer eine
            // alte 64er-Welt. Die Welt selbst traegt das Raster schon (oben), der naechste
            // Start sperrt also weiter, bis die Datei da ist.
            sperreParzellen("Rasterstempel nicht geschrieben (" + e.getMessage() + ") - bitte"
                    + " " + Rasterwahl.STEMPEL_DATEI + " mit " + plan.alsText() + " in "
                    + ordner.getPath() + " anlegen und neu starten.");
        }
    }

    /** [43d] Sperrt /parzelle fuer diesen Lauf - laut, weil es im Spiel kaputt aussieht. */
    private void sperreParzellen(String grund) {
        parzellenSperre = grund;
        getLogger().severe(grund + " /parzelle ist bis zum naechsten Start gesperrt.");
    }

    /**
     * Setzt die Weltgrenze und gibt zurueck, welche Stadt ab jetzt gilt.
     *
     * <p>Laeuft auf jedem Weg, auf dem die Welt in den Server kommt, und vor jeder
     * Vorgenerierung - "erst Grenze setzen, dann vorgenerieren" (Plan Abschnitt 4).
     *
     * <p>Die Grenze wird bei jedem Start neu gesetzt. Das heilt auch den Fall, dass die
     * Datei verloren geht, in der sie steht: Sie liegt nicht in der level.dat, sondern
     * unter dimensions/freimarken/markstadt/data/minecraft/world_border.dat - ein
     * Sicherungsmuster, das sie dort nicht sucht, findet sie nicht.
     */
    private Stadtgrenze richteWeltgrenzeEin(World welt, Weltangabe angabe) {
        int ausEinstellung = angabe.kante();
        if (!angabe.hatGrenze()) {
            // Die Markstadt ist die eine Welt, die ohne Grenze nicht auskommt: Aus ihr
            // kommen die Parzellennummern. Ohne Eintrag gilt deshalb der Plan, nicht die
            // Grenzenlosigkeit - und das steht hier, damit es im Protokoll steht.
            ausEinstellung = Stadtgrenze.MARKSTADT_KANTE;
            getLogger().info("welten." + MARKSTADT + ".kante gilt nicht - die Markstadt"
                    + " braucht eine Grenze, es gilt der Planwert " + ausEinstellung + ".");
        }
        WorldBorder rand = welt.getWorldBorder();
        double inDerWelt = rand.getSize();
        boolean bestaetigt = Stadtgrenze.sprungText(ausEinstellung, inDerWelt)
                .equals(angabe.sprungBestaetigt());

        int wirksam = Stadtgrenze.wirksameKante(plan, ausEinstellung, inDerWelt, bestaetigt);
        Stadtgrenze neu = Stadtgrenze.ausKante(plan, wirksam);
        String klage = Grenzregel.klage("welten." + MARKSTADT, ausEinstellung, inDerWelt,
                wirksam, Stadtgrenze.mindestKante(plan));
        if (klage != null) {
            getLogger().severe(klage);
        }
        rand.setCenter(neu.mitte(), neu.mitte());
        rand.setSize(neu.kante());
        // Genau der aeussere Mauer-Weg-Ring wird rot umrandet, nicht bebaubares Land.
        rand.setWarningDistance(plan.wegBreite());
        // Eine Mauer, keine Falle: Wer heute weit draussen ausloggt, soll beim naechsten
        // Einloggen nicht am Grenzschaden sterben.
        rand.setDamageAmount(0.0);
        getLogger().info("Weltgrenze " + (long) neu.kante() + " um " + neu.mitte() + "/"
                + neu.mitte() + " - Parzellen " + neu.bereichText()
                + ", " + neu.parzellenZahl() + " Stueck");
        return neu;
    }

    /**
     * Zeigt den Zustand der Welt - und liest dafuer echte Bloecke aus.
     *
     * <p>Absichtlich keine Berechnung: Der Rasterplan wuerde dieselbe Antwort liefern, ohne
     * dass je ein Chunk erzeugt wurde. Gefragt ist hier aber, was WIRKLICH in der Welt
     * steht.
     */
    private void zeigeWelt(Audience empfaenger) {
        if (markstadt == null) {
            empfaenger.sendMessage(Component.text("Die Markstadt fehlt.", NamedTextColor.RED));
            return;
        }
        empfaenger.sendMessage(Component.text("Markstadt", NamedTextColor.GOLD));
        empfaenger.sendMessage(Component.text(
                "Schluessel " + markstadt.key().asString()
                        + " \u00b7 Raster " + plan.parzellenBreite() + "x" + plan.parzellenTiefe()
                        + "+" + plan.wegBreite()
                        + " · Boden y=" + Stadtboden.BODEN,
                NamedTextColor.GRAY));

        WorldBorder rand = markstadt.getWorldBorder();
        empfaenger.sendMessage(Component.text(
                "Grenze gemessen: Kante " + (long) rand.getSize() + " um "
                        + rand.getCenter().getX() + "/" + rand.getCenter().getZ(),
                NamedTextColor.GRAY));
        empfaenger.sendMessage(Component.text(
                "Grenze gerechnet: Parzellen " + grenze.bereichText()
                        + " \u00b7 " + grenze.parzellenZahl() + " Stueck",
                NamedTextColor.GRAY));

        int y = Stadtboden.BODEN;
        probe(empfaenger, "Parzellenmitte", plan.mitteX(0), y, plan.mitteZ(0));
        probe(empfaenger, "Parzellenrand ", plan.parzellenBreite() - 1, y, 10);
        probe(empfaenger, "Mauer         ", plan.parzellenBreite(), y, 10);
        probe(empfaenger, "Weg           ", plan.parzellenBreite() + 3, y, 10);
        probe(empfaenger, "Mauerkrone    ", plan.parzellenBreite(), y + 1, 10);
    }

    /**
     * Richtet den direkten Handel ein (Plan 7.3).
     *
     * <p>EINE {@link Handelskasse}, auch fuer die Kistenshops: In ihr steht ein offener Fall,
     * und Uebergabe, Takt und Abschalten muessen denselben sehen.
     */
    private void richteHandelEin() {
        // Gelaufene Takte und keine Wanduhr: Nach einem Haenger waere die Sperre sonst vorbei,
        // bevor der andere die Aenderung ueberhaupt geschickt bekam.
        LongSupplier takte = () ->
                TimeUnit.MILLISECONDS.toNanos(50L * getServer().getCurrentTick());
        Handelsdatei datei = new Handelsdatei(getDataFolder(), getLogger());
        handelskasse = datenbank == null
                ? new Handelskasse(kasse, zug, Handelskasse.Merker.keiner(), Optional.empty())
                : new Handelskasse(kasse, zug, datei, datei.lies());
        handelsklaerung = new Handelsklaerung(handelskasse, Spielername::von, sprache::betrag,
                getLogger());
        // Sofort: Solange niemand da ist, kann auch niemand die Mark ausgeben.
        handelsklaerung.imTakt();
        Spaeter spaeter = (ticks, was) ->
                getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
        handelsfenster = new Handelsfenster(Handelsfenster.Hand.ueberBukkit(),
                getServer()::getPlayer, sprache, spaeter, takte);
        Anfragen anfragen = new Anfragen(
                () -> wirtschaft.werte().spielerhandel().anfrageSekunden());
        handelBefehle = new HandelBefehle(anfragen, () -> wirtschaft.werte().spielerhandel(),
                kasse, handelsfenster, sprache, takte, getLogger());
        Handelsvollzug<ItemStack> vollzug = new Handelsvollzug<>(
                new Handelsgepaeck(getServer()::getPlayer,
                        () -> wirtschaft.werte().spielerhandel()),
                handelskasse, handelsklaerung, handelsfenster, Spielername::von,
                sprache::betrag, takte, getLogger());
        getServer().getPluginManager().registerEvents(new Handelswache(handelsfenster, vollzug,
                anfragen, spaeter, takte), this);
    }

    /**
     * Richtet das Reisen ein - beide Wege aus Plan 4.3 und die Sperre fuer den dritten.
     *
     * <p>Die Respawn-Welt wird HIER gesetzt und nicht weiter oben: {@code setRespawnWorld}
     * sucht die Dimension, und vor dem Weltenbau faellt diese Suche auf die Ueberwelt
     * zurueck. Der Aufruf ist ausserdem dauerhaft - er schreibt in die level.dat der
     * Hauptwelt. Deshalb steht die vorige Welt im Protokoll: Ohne sie waere nicht mehr
     * festzustellen, worauf man zurueckstellen muesste.
     */
    private void richteReisenEin(String ankunftsweltName) {
        var rueckweg = new Rueckweg();
        var offeneAnfragen = new Anfragen(
                () -> wirtschaft.werte().spielerhandel().anfrageSekunden());
        aufwaermzeit = new Aufwaermzeit(this, sprache);
        getServer().getPluginManager().registerEvents(aufwaermzeit, this);
        // Nach dem Schluesseltext und nicht nach dem Namen aus der Datei: Eine Hauptwelt
        // des Servers, die zufaellig "altfurt" heisst, traegt sonst Altfurts Spielmodus.
        Map<String, Weltangabe> nachSchluessel = new LinkedHashMap<>();
        welten.forEach((name, w) -> {
            Weltangabe angabe = angaben.get(name);
            if (angabe != null) {
                nachSchluessel.put(w.key().asString(), angabe);
            }
        });
        // Die Karte steht VOR der Reise und nicht wie bis zum 25.11.2026 hinter dem
        // Riegel gegen die fehlende Ankunftswelt: Die Reise bekommt die Zutrittsfrage
        // im Konstruktor, und drei Befehle bekommen die Reise zwei Zeilen spaeter.
        // Ohne Ankunftswelt bricht diese Methode ab - die Karte waere dann nie
        // gebaut, und jede Welt stuende jedem offen.
        //
        // welt == null kann der Riegel in Reise.pruefe nicht durchlassen; gefragt wird
        // es trotzdem, damit diese Zeile fuer sich richtig ist und nicht erst im
        // Zusammenspiel mit einer anderen Datei.
        // Mit Kasse: /tpa, /tpahere, /zurueck und /warp kosten [06.12.2026, B3]. Die Werte
        // werden beim Gebrauch gefragt, damit /freimarken neuladen sie aendert.
        reise = new Reise(getLogger(), rueckweg, aufwaermzeit, sprache,
                (wer, welt) -> Zutrittsregel.pruefe(
                        welt == null ? null : nachSchluessel.get(welt.key().asString()),
                        wer::hasPermission),
                new de.freimarken.kern.Reisekasse(kasse, zug),
                () -> wirtschaft.werte().reisekosten(), ankunftsweltName);
        // [37d] Wie eine Welt als Reiseziel heisst (/warp, Tor): aus DERSELBEN Karte wie
        // der Zutritt, damit Absage und Saetze dieselbe Welt meinen.
        reise.gibWeltnamen(welt -> {
            Weltangabe angabe = nachSchluessel.get(welt.key().asString());
            return angabe == null ? null : angabe.anzeige();
        });
        // [R61a] Das Feld beim Aufruf gelesen: Der Schutz entsteht am Ende des Starts.
        reise.gibAnkunftshaus(this::imAnkunftshaus);
        // Die Platzwerte beim Gebrauch gefragt, damit /freimarken neuladen sie aendert.
        de.freimarken.kern.Heimatbuch heimatbuch = new de.freimarken.kern.Heimatbuch(
                heimatablage, () -> wirtschaft.werte().reisekosten().heimat(), kasse, zug,
                warpverzeichnis);
        heimatbuch.gibSteuersperre(steuerweiche);
        // [I44] Weitere Heimatpunkte aus dem Muenzhaus - das Feld beim Aufruf gelesen,
        // gleich welches zuerst entsteht.
        heimatbuch.gibZusatzplaetze(wer -> {
            Kosmetikhaus haus = kosmetikhausFuerAusbau;
            return haus == null ? 0 : haus.heimatplaetze(wer);
        });
        heimatBefehle = new HeimatBefehle(heimatbuch,
                () -> wirtschaft.werte().reisekosten().heimat(), reise,
                sprache, freistadtbuch,
                freistadtbuch == null ? null : weltschluessel(freistadtwelt),
                // richteWolkenEin lief schon - ohne Wolkenwelt bleibt das Buch null.
                wolkenbuch, wolkenbuch == null ? null : weltschluessel(wolkenwelt));
        warpBefehle = new WarpBefehle(warpverzeichnis, welten, reise, sprache,
                freistadtbuch, welten.get(freistadtwelt), heimatBefehle);
        weitreise = new Weitreise(reise, sprache, this::imAnkunftshaus, this::farmwelt,
                (welt, ort) -> sicherungAn(welt.key().asString(), ort[0], ort[1]).isPresent(),
                Chunkbereit.server(getLogger()), Ankunftspunkt::griffAuf, Math::random,
                System::currentTimeMillis, getLogger());
        warpBefehle.gibWeitreise(weitreise);
        grundwahl = new Grundwahl(reise, sprache, kasse::guthaben,
                Chunkbereit.server(getLogger()), Ankunftspunkt::griffAuf,
                bis -> java.util.concurrent.ThreadLocalRandom.current().nextInt(bis));
        if (befehle != null) {
            befehle.gibWahl(grundwahl);
        }
        rueckwegBefehle = new RueckwegBefehle(rueckweg, reise, sprache);
        anfragenBefehle = new AnfragenBefehle(offeneAnfragen, reise, sprache);
        getServer().getPluginManager().registerEvents(
                new Rueckwegwache(rueckweg, offeneAnfragen), this);

        Set<String> eigene = welten.values().stream()
                .map(w -> w.key().asString())
                .collect(java.util.stream.Collectors.toSet());
        Portalwache portalwache = new Portalwache(eigene, sprache);
        richteEndportaleEin(portalwache); // [R49b F49c]
        getServer().getPluginManager().registerEvents(portalwache, this);

        World ankunftswelt = welten.get(ankunftsweltName);
        if (ankunftswelt == null) {
            if (!ankunftsweltName.isEmpty()) {
                getLogger().severe("reisen.ankunftswelt nennt " + ankunftsweltName
                        + ", aber diese Welt gibt es nicht. Es gibt keine Tore, und ein"
                        + " neuer Spieler erscheint da, wo der Server ihn hinsetzt.");
            }
            return;
        }
        if (!ankunftswelt.equals(getServer().getRespawnWorld())) {
            World vorher = getServer().getRespawnWorld();
            getServer().setRespawnWorld(ankunftswelt);
            getLogger().info("Respawn-Welt war "
                    + (vorher == null ? "nicht gesetzt" : vorher.key().asString())
                    + ", ist jetzt " + ankunftswelt.key().asString()
                    + " - hier kommt an, wer neu ist oder ohne Bett stirbt. Die Angabe"
                    + " bleibt in der Weltdatei stehen; zum Zuruecknehmen die vorige Welt"
                    + " in reisen.ankunftswelt eintragen.");
        }
        ankunftswache = new Ankunftswache(ankunftswelt, nachSchluessel, kasse, getLogger(),
                sprache, was -> getServer().getScheduler().runTask(this, was));
        getServer().getPluginManager().registerEvents(ankunftswache, this);

        // IMMER angemeldet, auch ohne ein einziges Tor [25.11.2026]: Mit
        // /portal setzen kann im Spiel eines dazukommen, und eine Wache, die beim
        // Start nicht angemeldet wurde, bemerkt es nie. Der Zuhoerer kostet bei
        // leerem Buch drei Vergleiche je Blockwechsel.
        torwache = new Torwache(ankunftswelt, welten, torbuch, reise);
        getServer().getPluginManager().registerEvents(torwache, this);
        if (torwache.hatTore()) {
            getLogger().info(torbuch.anzahl() + " Tore in "
                    + ankunftswelt.key().asString() + " (" + Torbuch.DATEI + ").");
            pruefeTore(ankunftswelt);
        } else {
            getLogger().info("Keine Tore in " + Torbuch.DATEI + " - gereist wird"
                    + " nur mit /warp, bis eines mit /portal setzen dazukommt.");
        }
        World ladenweltOder = welten.get(ladenwelt);
        if (ladenverzeichnis.leer()) {
            getLogger().info("Keine Ladeneinheiten eingetragen - die Markthalle wartet.");
        } else if (ladenweltOder == null) {
            getLogger().severe("Die Ladenwelt \"" + ladenwelt + "\" ist nicht geladen - die "
                    + ladenverzeichnis.anzahl() + " Ladeneinheiten sind nicht zu pruefen.");
        } else {
            pruefeLadeneinheiten(ladenweltOder);
        }
    }

    /**
     * Die Welt der Freistaedte und das Buch darueber.
     *
     * <p>Fehlt die Welt, bleibt das Buch {@code null} und {@code /freistadt} sagt es -
     * der Server laeuft weiter. Das ist die Form der Ladenwelt und nicht die der
     * Markstadt: Jene kostet den Start, weil aus ihr die Parzellennummern kommen.
     */
    private void richteFreistaedteEin() {
        World welt = welten.get(freistadtwelt);
        if (welt == null) {
            getLogger().severe("freistaedte.welt ist " + freistadtwelt + ", und diese"
                    + " Welt steht nicht im Abschnitt welten: - /freistadt bleibt ohne"
                    + " Wirkung. Trag sie dort mit art: stadtfelder ein.");
            return;
        }
        Weltangabe angabe = angaben.get(freistadtwelt);
        if (angabe == null || angabe.art() != Weltangabe.Art.STADTFELDER) {
            getLogger().severe("freistaedte.welt ist " + freistadtwelt + ", aber dort"
                    + " steht nicht art: stadtfelder - /freistadt bleibt ohne Wirkung."
                    + " In einer Welt ohne Stadtfelder gaebe es keine Felder zu"
                    + " vergeben.");
            return;
        }
        // Die Grenze aus DERSELBEN Angabe, aus der die Welt entstand - und ueber
        // Feldgrenze und nicht ueber die Zahl aus der Datei: Jene ist ein WUNSCH, aus
        // 6000 werden 20 Felder je Achse. Wer das ueberspringt, vergibt eine Stadt,
        // deren Mitte vor der eigenen Weltgrenze liegt.
        Feldgrenze grenze = Feldgrenze.ausKante(stadtfelder.plan(),
                Feldgrenze.wirksameKante(stadtfelder.plan(), angabe.kante(),
                        welt.getWorldBorder().getSize(), false));
        freistadtbuch = new Freistadtbuch(grenze, lager, kasse, stadtkasse,
                warpverzeichnis, wirtschaft, kosmetikablage, zug);
        // DER BESUCHSSTEMPEL [Plan 16, Teil E4], und er entsteht HIER und nicht in
        // richteSpielzeitEin: Dort gibt es das Freistadtbuch nicht, und ein zweites
        // waere eine zweite Rechnung darueber, wo ein Feld liegt. Der Minutentakt
        // entsteht spaeter (richteSpielzeitEin laeuft nach richteFreistaedteEin) und
        // bekommt ihn als Mitfahrer.
        besuchslauf = new Besuchslauf(freistadtbuch, uhr, wirtschaft, sprache,
                getLogger());
        // DER VERFALL [Plan 16, Teil E5]. Er ist Mitfahrer UND Zuhoerer: Der Lauf
        // haengt am Minutentakt (richteSpielzeitEin, spaeter), die WARNUNG am Beitritt -
        // und die muss dort haengen, weil ein abwesender Stadtbesitzer sonst nie
        // erfaehrt, dass seine Stadt ablaeuft.
        verfallslauf = new Verfallslauf(freistadtbuch, weltschluessel(freistadtwelt),
                uhr, wirtschaft, sprache, getLogger());
        getServer().getPluginManager().registerEvents(verfallslauf, this);
        // Das Verzeichnis der Stadtnamen fuellen, und die Zahl daraus in die
        // Startzeile: Der Vorschlagsgeber von /warp freistadt <name> liest es bei
        // jedem Tastendruck, und ein leeres Verzeichnis schluege nie etwas vor.
        // Die Zeile ist zugleich der Beleg, dass gefuellt wurde.
        //
        // GEFANGEN, nach dem Vorbild von richteShopsEin: Das ist der erste Griff in
        // die Ablage NACH dem Weltenbau, und der dauert bei einer neuen Welt Minuten.
        // Faellt die Datenbank in dieser Zeit aus, riss die Ausnahme bisher den ganzen
        // onEnable ab - also auch die Reisen, die Spielzeit und ALLE Befehle, und die
        // Markstadt staende geladen und ohne Schutzwache da. Das Verzeichnis ist
        // nach seinem eigenen Javadoc das Harmloseste dieses Bereichs: Es traegt
        // Vorschlaege und keine Taten. Der Preis eines Fangs ist darum ein leeres
        // Vorschlagsfenster, waehrend /warp freistadt <name> weiter die Ablage fragt
        // und ankommt.
        int gegruendet;
        try {
            gegruendet = freistadtbuch.erneuereVerzeichnis(welt.key().asString());
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.SEVERE, "Die Freistaedte sind nicht"
                    + " zu lesen - das Vorschlagsfenster von /warp freistadt bleibt in"
                    + " diesem Lauf LEER. Gegruendet und angereist wird weiter: Beides"
                    + " fragt die Ablage unmittelbar. Wer den Namen seiner Stadt tippt,"
                    + " kommt an.", fehler);
            gegruendet = -1;
        }
        // BAHN-L44: alte Stadtregeln mit unsichtbaren Zeichen einmalig bereinigen.
        try {
            for (Freistadtbuch.Regelbereinigung bereinigt
                    : freistadtbuch.bereinigeAlteRegeln(welt.key().asString())) {
                getLogger().info("Stadtregel von " + bereinigt.name() + " (#" + bereinigt.id()
                        + ") bereinigt - unsichtbare Zeichen entfernt"
                        + (bereinigt.nachher() == null ? ", nichts Sichtbares blieb: Regel"
                        + " geloescht." : ". Neu: " + bereinigt.nachher()));
            }
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.WARNING, "Alte Stadtregeln liessen sich"
                    + " nicht bereinigen - der naechste Start versucht es wieder.", fehler);
        }
        // DIE GRUNDSTUECKE [Teil C2] - vor der Wache, denn die fragt sie mit.
        //
        // GEFANGEN wie das Verzeichnis darueber: Faellt die Grundstuecksablage aus,
        // laeuft der Server mit dem Schutz von Teil C1 weiter - jede Stadt ist dann als
        // Ganzes geschuetzt, nur die Grundstuecke darin nicht. Ein Abbruch waere hier
        // falsch: Ohne Grundstuecke ist eine Stadt weniger fein geschuetzt, OHNE WACHE
        // ist sie gar nicht geschuetzt.
        try {
            int zellen = grundstuecksablage.fuellen(welt.key().asString());
            grundstuecksbuch = new Grundstuecksbuch(grenze, lager, grundstuecksablage,
                    kasse, stadtkasse, wirtschaft, zug);
            freistadtbuch.gibGrundstuecke(grundstuecksablage);
            // [N48] DIE VERLORENE AUFLAGE: Kauf und Aufloesen fragen das Freistadtbuch vor
            // und nach der Tat (EINE Stelle); ohne diese Zeile fielen Teleporter und
            // Ladenrecht wieder wortlos weg.
            grundstuecksbuch.gibAuflagenwache(freistadtbuch.auflagenwache());
            richteStadthinweiseEin();
            // DIE AUSBAUSTUFEN [07.12.2026, C1] - in BEIDE Buecher, dasselbe Stueck. Ohne
            // diese Zeilen waere das ganze Feld nutzbar und /freistadt ausbau sagte "aus".
            try {
                de.freimarken.kern.Stadtausbau ausbau = new de.freimarken.kern.Stadtausbau(
                        ausbauablage, grenze.plan(), wirtschaft);
                freistadtbuch.gibAusbau(ausbau);
                grundstuecksbuch.gibAusbau(ausbau);
                // Stadtschmuck je Stufe [C1 Vorteil b] - ohne diese Zeile gaebe es jeden
                // Schmuck auf jeder Stufe.
                ausbauFuerKosmetik = ausbau;
                if (kosmetikhausFuerAusbau != null) {
                    kosmetikhausFuerAusbau.gibStufenregel(ausbau::schmuckErlaubt);
                }
                getLogger().info("Ausbaustufen: "
                        + wirtschaft.werte().freistaedte().ausbau().text() + ".");
            } catch (RuntimeException fehler) {
                getLogger().log(java.util.logging.Level.SEVERE, "Die Ausbaustufen sind"
                        + " nicht zu lesen - in diesem Lauf ist das GANZE Stadtfeld"
                        + " nutzbar, und /freistadt ausbau verkauft nichts.", fehler);
            }
            getLogger().info("Grundstuecke: " + zellen + " in "
                    + grundstuecksablage.belegteZellen() + " Zellen, hoechstens "
                    + wirtschaft.werte().freistaedte().hoechstzellen()
                    + " Zellen je Grundstueck. In einem vergebenen Grundstueck baut nur"
                    + " sein Besitzer - auch der Stadtbesitzer nicht.");
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.SEVERE, "Die Grundstuecke sind nicht"
                    + " zu lesen - in diesem Lauf gibt es KEINE: kein Zuschneiden, und"
                    + " in jeder Stadt baut wieder nur ihr Besitzer (auch dort, wo er"
                    + " Grundstuecke vergeben hat). Die Staedte selbst bleiben"
                    + " geschuetzt.", fehler);
            // UND DIE AUFLAGE FAELLT MIT, in BEIDE Riegel [Plan 16]. Diese Zeile sagt
            // das Freistadtbuch an zwei Stellen zu, und geschrieben war sie bis zum
            // 17.11.2026 nicht - eine Regel, die halb wirkt und davon schweigt, sieht
            // im Spiel aus wie eine kaputte. Eigenes severe und kein Anhaengsel an die
            // Zeile darueber: Wer "Grundstuecke" liest, denkt an Zuschnitte und nicht
            // an Teleporter.
            getLogger().severe("Und damit faellt die AUFLAGE aus - in beide Richtungen"
                    + " durchlassend: Buergerschaft ist aus den Grundstuecken"
                    + " abgeleitet, also kann sie in diesem Lauf keine Stadt erfuellen."
                    + " Jeder kommt per /warp freistadt in jede Stadt, und in jeder"
                    + " Stadt entstehen neue Kistenshops. Eine Wirtschaftsregel, die"
                    + " ausfaellt, darf nicht den Zugang kosten - aber sie soll es"
                    + " sagen.");
            grundstuecksbuch = null;
        }

        // Die Wache unmittelbar nach dem Buch, und aus DERSELBEN Instanz: Zwei Buecher
        // waeren zwei Rechnungen darueber, wo ein Feld liegt - und die eine entschiede,
        // wem es gehoert, die andere, wer darauf bauen darf.
        stadtwache = new Stadtwache(freistadtbuch, weltschluessel(freistadtwelt),
                sprache, getLogger());
        getLogger().info("Stadtschutz aktiv in " + welt.key().asString()
                + " - in einem Stadtfeld baut nur, wem die Stadt gehoert oder wer dort"
                + " Mitbauer ist. Zwischen den Feldern baut NIEMAND, auch der Nachbar"
                + " nicht: Ein Block in der Leere ist der erste Block einer Bruecke.");
        getLogger().info("Freistaedte: Welt " + welt.key().asString() + ", Felder "
                + grenze.von() + ".." + grenze.bis() + " je Achse, bis zu "
                + grenze.staedteZahl() + " Staedte, davon "
                + (gegruendet < 0 ? "UNBEKANNT VIELE (die Ablage antwortete nicht)"
                        : gegruendet + " gegruendet") + ".");
    }

    /**
     * Die Freistaedte auf der Karte [Plan 15 Zeile 18a, K7; Bahn H42].
     *
     * <p><b>Ohne Abhaengigkeit zu einem Kartenprogramm</b> (Nutzerentscheid 12.12.): Der
     * Lauf schreibt die Ebene als neutrale Datei nach plugins/Freimarken/karte/, und der
     * Manager traegt sie in die Karte ein. Stadtschmuck ist zu kaufen, solange das
     * Kartenprogramm auf diesem Server laeuft - gefragt wird bei jedem Kauf, nur nach dem
     * Pluginnamen [R3, K7-Fund 4].
     */
    private void richteKarteEin() {
        if (freistadtbuch == null) {
            // richteFreistaedteEin hat schon gesagt, warum es keine Freistaedte gibt.
            return;
        }
        kartenziel = Stadtkarte.melde(this, welten.get(freistadtwelt));
        kartenlauf = new Kartenlauf(freistadtbuch, kosmetikablage,
                () -> wirtschaft.werte().muenzhaus().kosmetik(), sprache, kartenziel,
                weltschluessel(freistadtwelt), getLogger());
        // DER BUENDNISNAME [41c] in den Zeilen jeder Mitgliedsstadt - spaet gelesen: Die
        // Buendnisse entstehen erst nach der Karte (richteBuendnisseEin).
        kartenlauf.gibBuendnisse(() -> {
            de.freimarken.kern.Buendnisbuch buch = buendnisbuch;
            return buch == null ? List.of() : buch.alle();
        });
        // Der erste Stand gleich nach dem Start, ERZWUNGEN: Die Datei soll den Stand dieses
        // Laufs tragen, auch wenn sie von einem frueheren schon gleich aussieht.
        getServer().getScheduler().runTask(this, () -> {
            if (kartenlauf != null) {
                kartenlauf.jetzt(true);
            }
        });
        getLogger().info("Karte: Freistaedte gehen als Datei nach plugins/Freimarken/"
                + Stadtkarte.ORDNER + "/" + Stadtkarte.DATEI + " (Ebene \""
                + sprache.wort(KosmetikSatz.KARTE_EBENE, Einsatz.keine()) + "\", "
                + (wirtschaft.werte().muenzhaus().kosmetik().karte().an() ? "an"
                        : "AUS - muenzhaus.kosmetik.karte.an ist false, Stadtschmuck ist"
                                + " darum nicht zu kaufen")
                + "); der Manager traegt sie in die Karte ein. Stadtschmuck ist zu kaufen,"
                + " solange " + Stadtkarte.ANZEIGER + " auf diesem Server laeuft ("
                + (kartenziel.angemeldet() ? "jetzt ja" : "jetzt NICHT") + ").");
    }

    /**
     * Die Welt der Meerinseln und das Buch darueber [Schritt 10].
     *
     * <p>Dieselbe Form wie {@link #richteFreistaedteEin()}: Fehlt die Welt, bleibt das
     * Buch {@code null} und {@code /werder} sagt es - der Server laeuft weiter. Die
     * Markstadt kostet den Start, weil aus ihr die Parzellennummern kommen; aus
     * Hafenwerder kommt nichts, was der Rest des Spiels braucht.
     *
     * <p>Zwei Klagen und nicht eine: Eine fehlende Welt ist ein anderer Fehler als eine
     * Welt mit falscher Art, und der Betreiber muss Verschiedenes tun.
     */
    private void richteInselnEin() {
        World welt = welten.get(inselwelt);
        if (welt == null) {
            getLogger().severe("inseln.welt ist " + inselwelt + ", und diese Welt steht"
                    + " nicht im Abschnitt welten: - /werder bleibt ohne Wirkung. Trag"
                    + " sie dort mit art: inseln ein.");
            return;
        }
        Weltangabe angabe = angaben.get(inselwelt);
        if (angabe == null || angabe.art() != Weltangabe.Art.INSELN) {
            getLogger().severe("inseln.welt ist " + inselwelt + ", aber dort steht nicht"
                    + " art: inseln - /werder bleibt ohne Wirkung. In einer Welt ohne"
                    + " Inselfelder gaebe es keine Insel zu nehmen.");
            return;
        }
        // Die Grenze aus DERSELBEN Angabe, aus der die Welt entstand - und ueber
        // Inselgrenze und nicht ueber die Zahl aus der Datei: Jene ist ein WUNSCH, aus
        // 5000 werden 18 Felder je Achse. Wer das ueberspringt, vergibt eine Insel,
        // deren Mitte vor der eigenen Weltgrenze liegt.
        Inselgrenze grenze = Inselgrenze.ausKante(inseln.plan(),
                Inselgrenze.wirksameKante(inseln.plan(), angabe.kante(),
                        welt.getWorldBorder().getSize(), false));
        inselbuch = new Inselbuch(grenze, lager, kasse, wirtschaft, zug);
        // Die Wache unmittelbar nach dem Buch, und aus DERSELBEN Instanz: Zwei Buecher
        // waeren zwei Rechnungen darueber, wo ein Feld liegt - und die eine entschiede,
        // wem es gehoert, die andere, wer darauf bauen darf.
        inselwache = new Inselwache(inselbuch, weltschluessel(inselwelt), sprache,
                getLogger());
        getLogger().info("Meerinseln: Welt " + welt.key().asString() + ", Felder "
                + grenze.von() + ".." + grenze.bis() + " je Achse, bis zu "
                + grenze.inselnZahl() + " Inseln zu " + wirtschaft.werte().inseln()
                .preis() + " Mark. Feld 0/0 ist die Ankunftsinsel und bleibt frei.");
        getLogger().info("Inselschutz aktiv in " + welt.key().asString()
                + " - auf einer Insel baut nur, wem sie gehoert oder wer dort Mitbauer"
                + " ist. Im offenen Meer baut NIEMAND, auch der Nachbar nicht: Es ist"
                + " das oeffentliche Wasser des Archipels.");
        richteAngelnEin(welt);
    }

    /**
     * Setzt die Platzhalterbauten Altfurts, soweit sie fehlen [Plan 2.1, 23.11.2026].
     *
     * <p><b>Nur was FEHLT</b>: Gefragt wird je Bau EIN Block - die Wandecke eine Ebene
     * ueber dem Boden. Dieselbe Linie wie bei der Ankunftsplattform in Wolkenwerder, und
     * aus demselben Grund: Ein Start, der jedes Mal alles neu setzt, raeumte die
     * Einrichtung des Betreibers ab.
     *
     * <p>Berichtet wird in EINER Zeile und nicht je Haus: Neun Zeilen, von denen acht
     * "steht schon" sagen, sind acht Zeilen, die niemand liest. Nur wenn wirklich gesetzt
     * wurde, nennt die Meldung die Namen und die Blockzahl.
     *
     * <p>Fehlt die Welt, gibt es eine Klage und keinen Wurf: Ein Server, dessen Altfurt
     * nicht geladen ist, soll starten - er hat dann nur kein Altfurt.
     */
    private void richteAltfurtEin() {
        if (platzhalterbauten.leer()) {
            return;
        }
        World welt = welten.get(bautenwelt);
        if (welt == null) {
            getLogger().severe("Die Platzhalterbauten liegen in \"" + bautenwelt
                    + "\", und diese Welt ist nicht geladen - es wird nichts gesetzt."
                    + " Steht sie im Abschnitt welten:?");
            return;
        }
        Weltgriff griff = new Weltgriff.AufDerWelt(welt);
        Strukturgriff strukturen = new Strukturgriff.AufDerWelt(welt,
                getServer().getStructureManager(),
                new java.io.File(getDataFolder(), Strukturgriff.ORDNER));
        // NUR AUS DER DATEI [Nutzerentscheid 12.12.2026]: Der gerechnete Rueckfall ist
        // gestrichen. Ein Bau ohne passende Datei bleibt ungesetzt und wird beklagt.
        List<String> ausDatei = new ArrayList<>();
        int ungesetzt = 0;
        long bloecke = 0L;
        for (Platzhalterbau bau : platzhalterbauten.alle()) {
            if (altfurtaufbau.stehtSchon(bau, griff)) {
                continue;
            }
            Altfurtaufbau.Ergebnis ergebnis = altfurtaufbau.baue(bau, strukturen);
            if (ergebnis.klage() != null) {
                getLogger().severe(ergebnis.klage());
            }
            if (ergebnis.weg() == Altfurtaufbau.Weg.STRUKTUR) {
                bloecke += ergebnis.bloecke();
                ausDatei.add(bau.schluessel());
            } else {
                ungesetzt++;
            }
        }
        if (ausDatei.isEmpty() && ungesetzt == 0) {
            getLogger().info("Altfurt steht: " + platzhalterbauten.anzahl()
                    + " Platzhalterbauten, nichts zu setzen.");
            return;
        }
        getLogger().warning("Altfurt: " + ausDatei.size() + " von "
                + platzhalterbauten.anzahl() + " Platzhalterbauten aus einer Datei gesetzt"
                + (ausDatei.isEmpty() ? "" : " (" + String.join(", ", ausDatei) + ")")
                + ", " + bloecke + " Bloecke; " + ungesetzt + " ohne Datei nicht gesetzt."
                + " Wer eines neu setzen will, nimmt seine Wandecke eine Ebene ueber dem"
                + " Boden weg.");
    }

    /**
     * Wolkenwerder: Grenze, Buch, Wache und die Ankunftsplattform [Schritt 11].
     *
     * <p>Zeile fuer Zeile wie {@link #richteInselnEin}, mit einem Schritt mehr: Die
     * Ankunftsplattform wird GEPRUEFT und notfalls gesetzt. In jeder anderen Welt macht
     * das der Weltgenerator einmal und fuer immer; hier gibt es keinen Block, den
     * jemand nicht gesetzt hat - und ohne festen Boden am Erscheinungspunkt fuehrt
     * dorthin GAR KEINE Reise.
     */
    private void richteWolkenEin() {
        World welt = welten.get(wolkenwelt);
        if (welt == null) {
            getLogger().severe("wolken.welt ist " + wolkenwelt + ", und diese Welt steht"
                    + " nicht im Abschnitt welten: - /wolke bleibt ohne Wirkung. Trag"
                    + " sie dort mit art: wolken ein.");
            return;
        }
        Weltangabe angabe = angaben.get(wolkenwelt);
        if (angabe == null || angabe.art() != Weltangabe.Art.WOLKEN) {
            getLogger().severe("wolken.welt ist " + wolkenwelt + ", aber dort steht nicht"
                    + " art: wolken - /wolke bleibt ohne Wirkung. In einer Welt ohne"
                    + " Wolkenfelder gaebe es keine Insel zu nehmen.");
            return;
        }
        // Die Grenze aus DERSELBEN Angabe, aus der die Welt entstand - und ueber
        // Wolkengrenze und nicht ueber die Zahl aus der Datei: Jene ist ein WUNSCH, aus
        // 20000 werden 38 Felder je Achse.
        Wolkengrenze grenze = Wolkengrenze.ausKante(wolken.plan(),
                Wolkengrenze.wirksameKante(wolken.plan(), angabe.kante(),
                        welt.getWorldBorder().getSize(), false));
        wolkenbuch = new Wolkenbuch(grenze, lager, kasse, wirtschaft, zug);
        // Die Wache unmittelbar nach dem Buch, und aus DERSELBEN Instanz - siehe
        // richteInselnEin.
        wolkenwache = new Wolkenwache(wolkenbuch, weltschluessel(wolkenwelt), sprache,
                getLogger());
        getLogger().info("Wolkeninseln: Welt " + welt.key().asString() + ", Felder "
                + grenze.von() + ".." + grenze.bis() + " je Achse, bis zu "
                + grenze.inselnZahl() + " Inseln. "
                + Wolkenliste.rechenprobe(wirtschaft.werte().wolken()));
        getLogger().info("Wolkenschutz aktiv in " + welt.key().asString()
                + " - auf einer Insel baut nur, wem sie gehoert oder wer dort Mitbauer"
                + " ist. In der LEERE baut niemand, auch der Nachbar nicht: Ein Block"
                + " darin ist der erste Block einer Bruecke.");
        if (richteErzeEin(welt)) {
            // NUR wenn die Staende gelesen sind - siehe das Feld aufgabenbuch.
            aufgabenbuch = new Aufgabenbuch(wolkenbuch, wolkenstaende, kasse, wirtschaft, zug);
            getLogger().info("Wolkenwerder: "
                    + Aufgabenliste.rechenprobe(wirtschaft.werte().wolken().aufgaben()));
            nenneAufgabenOhneWort();
            richtePflegeEin(welt);
        }
        setzeAnkunftsplattform(welt);
    }

    /**
     * Meldet jede Herausforderung, zu der es kein Wort gibt.
     *
     * <p>BEIM START und nicht beim ersten {@code /wolke aufgaben}: Sonst faellt es mitten
     * im Spiel auf, und zwar als Pfad in der Tafel eines Spielers.
     *
     * <p><b>Die Aufgabe bleibt trotzdem</b>, anders als bei einem Beruf ohne Wort (dort
     * bleibt Freimarken aus). Der Grund steht in {@link Aufgabenname}: Die Stufe einer
     * Insel ist die Zahl ihrer erfuellten Aufgaben, und eine weggefallene machte eine
     * Stufe dauerhaft unerreichbar - und damit ein Erz, das niemand mehr bekommt.
     */
    private void nenneAufgabenOhneWort() {
        List<String> ohneWort = new ArrayList<>();
        for (String schluessel : wirtschaft.werte().wolken().aufgaben().schluessel()) {
            if (!sprachstand.buch().saetze()
                    .containsKey(new Aufgabenname(schluessel).pfad())) {
                ohneWort.add(schluessel);
            }
        }
        if (ohneWort.isEmpty()) {
            return;
        }
        getLogger().severe("Zu " + ohneWort.size() + " Herausforderung(en) gibt es kein"
                + " Wort: " + String.join(", ", ohneWort) + ". In der Sprachdatei fehlt"
                + " je Zeile " + Aufgabenname.VORSILBE + "<name> -"
                + " sprache-vorlage.yml zeigt, wie sie aussieht. Abgeben laesst sich die"
                + " Aufgabe weiter; in der Tafel steht bis dahin ihr Pfad.");
    }

    /**
     * Punkte, Rangliste und Biomwechsel - die Haende der Teile E und F.
     *
     * <p>NACH dem Fuellen der Inselstaende und nur dann, aus demselben Grund wie beim
     * Aufgabenbuch: Eine Rangliste aus einem ungefuellten Zwischenspeicher zeigte jede
     * Insel bei 0 Punkten, und eine Abklingzeit, die den letzten Zaehlzeitpunkt nicht
     * kennt, liesse jede Insel sofort wieder zaehlen.
     *
     * <p>Die WELT geht in die zwei Haende hinein und wird dort gemerkt - anders als beim
     * Aufsetzen, das sie je Aufruf sucht. Das ist tragbar, weil die Haende mit der Welt
     * entstehen: Ist sie beim Start nicht da, gibt es sie nicht, und {@code /wolke punkte}
     * sagt es. Ein Neuladen baut sie neu.
     */
    private void richtePflegeEin(World welt) {
        Punktebuch punktebuch = new Punktebuch(wolkenbuch, wolkenstaende, wirtschaft,
                uhr);
        Inselzaehlung.Taktquelle takt = (schlag, abstand) -> {
            BukkitTask aufgabe = getServer().getScheduler()
                    .runTaskTimer(this, schlag, abstand, abstand);
            return aufgabe::cancel;
        };
        Inselzaehlung zaehlung = new Inselzaehlung(punktebuch,
                Inselzaehlung.ueberBukkit(welt), takt, getLogger());
        Biomhand biomhand = new Biomhand(takt, Biomhand.ueberBukkit(welt), getLogger());
        Biombuch biombuch = new Biombuch(wolkenbuch, wolkenstaende, kasse, wirtschaft, zug);
        biombuch.gibSteuersperre(steuerweiche);
        wolkenpflege = new WolkeBefehle.Pflege(punktebuch, zaehlung::zaehle, biombuch,
                (insel, biom, fertig) -> biomhand.setze(
                        new de.freimarken.kern.Chunkfolge(wolkenbuch.plan(), insel.x(),
                                insel.z()),
                        biom, wirtschaft.werte().wolken().punkte().chunksJeTakt(),
                        fertig));
        getLogger().info("Wolkenwerder: "
                + Punkteliste.rechenprobe(wirtschaft.werte().wolken().punkte())
                + " Biomwechsel: "
                + (wirtschaft.werte().wolken().biompreis() == 0L
                        ? "gratis"
                        : wirtschaft.werte().wolken().biompreis() + " Mark")
                + " je Wechsel, und zwar JEDES Mal.");
    }

    /**
     * Der Kobbelsteingenerator - Staende lesen und die Wache anmelden.
     *
     * <p>AUS {@code richteWolkenEin} gerufen und nicht aus {@code onEnable}, aus demselben
     * Grund, den {@link #richteAngelnEin} nennt: Die Tabelle gilt in Wolkenwerder, und ob
     * es die Welt gibt, ist genau dort entschieden.
     *
     * <p><b>Schlaegt das Fuellen fehl, wird KEINE Wache angemeldet</b>, und das ist die
     * sichere Richtung: Ein ungefuellter Zwischenspeicher nennt jede Insel Stufe 0. Dann
     * gaebe der Generator die Ausbeute des ersten Tages - auf Inseln, die ein Jahr alt
     * sind. Lieber reiner Kobbelstein, laut gemeldet, als eine Ausbeute, die stillschweigend
     * falsch ist.
     *
     * <p>Angemeldet wird die Wache auch bei einer LEEREN Tabelle: Was sie tut, haengt am
     * Wirtschaftsstand, und der ist neuladbar.
     *
     * @return ob die Inselstaende gelesen sind. {@code false} heisst: kein Generator und
     *         auch keine Herausforderungen - beide haengen an derselben Zahl
     */
    private boolean richteErzeEin(World welt) {
        try {
            wolkenstaende.fuellen();
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.SEVERE, "Die Inselstaende sind nicht"
                    + " zu lesen - in diesem Lauf gibt der Kobbelsteingenerator NUR"
                    + " Kobbelstein, und keine erfuellte Herausforderung wirkt auf die"
                    + " Ausbeute. Die Inseln selbst, ihr Schutz und /wolke bleiben"
                    + " unberuehrt.", fehler);
            return false;
        }
        getServer().getPluginManager().registerEvents(new Erzwache(
                weltschluessel(wolkenwelt), wirtschaft, wolkenbuch, wolkenstaende,
                marken, new java.util.Random(), getLogger()), this);
        getLogger().info("Kobbelsteingenerator aktiv in " + welt.key().asString()
                + " - " + wolkenstaende.groesse() + " Inseln mit Fortschritt gelesen. "
                + Wolkenliste.erzprobe(wirtschaft.werte().wolken().erze()));
        return true;
    }

    /**
     * Setzt die Startinsel einer gerade genommenen Insel - die Hand hinter
     * {@code WolkeBefehle.Aufsetzer}.
     *
     * <p>HIER und nicht im Befehl, weil hier die Welten liegen und weil die Bukkit-Griffe
     * ohne laufenden Server werfen: {@code new ItemStack} greift in das
     * Gegenstandsverzeichnis. Der Befehl kennt davon nur das Ergebnis - ja oder nein -,
     * und genau deshalb ist sein Zweig von einer Probe durchlaufbar.
     *
     * <p>Die Welt wird JE AUFRUF gesucht: Sie kann beim Start gefehlt haben und spaeter
     * da sein. Faellt das Setzen um, ist das Feld vergeben und leer - der Spieler liest
     * es, und das Protokoll auch.
     */
    private boolean setzeInsel(Parzelle insel) {
        World welt = welten.get(wolkenwelt);
        if (welt == null) {
            getLogger().severe("Insel " + insel.x() + "/" + insel.z() + " ist vergeben,"
                    + " aber " + wolkenwelt + " ist nicht geladen - sie steht nicht."
                    + " Mit /wolke zuruecksetzen ist es zu beheben.");
            return false;
        }
        try {
            int bloecke = wolkenaufbau.setze(insel.x(), insel.z(),
                    Wolkenplan.Insel.START, wolkenbuch.starttruhe(),
                    new Weltgriff.AufDerWelt(welt),
                    new Wolkenaufbau.Truhengriff.AufDerWelt(welt));
            getLogger().info("Wolkeninsel " + insel.x() + "/" + insel.z()
                    + " aufgesetzt: " + bloecke + " Bloecke fuer "
                    + Spielername.von(insel.eigentuemer()) + ".");
            return true;
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.SEVERE, "Insel " + insel.x() + "/"
                    + insel.z() + " liess sich nicht aufsetzen - das Feld ist vergeben"
                    + " und leer.", fehler);
            return false;
        }
    }

    /**
     * Setzt die Ankunftsplattform, wenn sie fehlt.
     *
     * <p><b>Der Generator backt sie</b>, und darum ist das hier kein zweiter Weg zu
     * derselben Tat, sondern eine Reparatur: Ein Chunk, der erzeugt wurde, bevor dieser
     * Generator die Plattform kannte - oder einer, in dem jemand sie abgebaut hat, bevor
     * die Wache stand -, laesst {@code Ankunftspunkt} in acht Ringen keinen festen Block
     * finden. Dann sagt {@code /warp wolkenwerder} ab, das Tor im Wolkenturm tut nichts,
     * und der Start klagt bei JEDEM Mal.
     *
     * <p>Gesetzt wird nur, wenn der Mittelblock FEHLT. Ohne diese Frage schriebe jeder
     * Start 810 Bloecke in dieselbe Stelle - und ein Spieler, der gerade dort steht,
     * saehe seine Welt bei jedem Neustart flackern.
     */
    private void setzeAnkunftsplattform(World welt) {
        Wolkenplan plan = wolken.plan();
        int mitte = plan.ankunftsMitte();
        if (welt.getBlockAt(mitte, Wolkenboden.BODEN, mitte).getType() != Material.AIR) {
            return;
        }
        // Steht das Ankunftshaus, wird hier NIE gesetzt [R61a] - auch nicht, wenn ihm genau
        // der Mittelblock fehlt: Die Plattform schriebe sich mitten hinein.
        if (ankunftsbau().steht(welt, Ankunftshaus.WOLKENWERDER)) {
            return;
        }
        int bloecke = wolkenaufbau.setze(Wolkenplan.ANKUNFTSFELD,
                Wolkenplan.ANKUNFTSFELD, Wolkenplan.Insel.ANKUNFT, Map.of(),
                new Weltgriff.AufDerWelt(welt),
                new Wolkenaufbau.Truhengriff.AufDerWelt(welt));
        getLogger().warning("Die Ankunftsplattform von " + welt.key().asString()
                + " fehlte und wurde neu gesetzt (" + bloecke + " Bloecke auf Feld 0/0,"
                + " Hoehe " + Wolkenboden.BODEN + "). Ohne festen Boden am"
                + " Erscheinungspunkt fuehrt dorthin keine Reise - weder /warp noch das"
                + " Tor im Wolkenturm.");
    }

    /**
     * Das eigene Angelgut von Hafenwerder [Plan 4.1, Schritt 10].
     *
     * <p>AUS {@code richteInselnEin} gerufen und nicht aus {@code onEnable}, und das ist
     * kein Zufall: Die Tabelle gilt in der Inselwelt, und ob es die gibt, ist genau dort
     * entschieden. Ein eigener Zweig im Start braeuchte dieselbe Pruefung ein zweites
     * Mal - und die zweite waere die, die eines Tages anders urteilt.
     *
     * <p>Angemeldet wird die Wache auch bei einer LEEREN Tabelle: Was sie tut, haengt am
     * Wirtschaftsstand, und der ist neuladbar. Eine Wache, die nur bei gefuellter Tabelle
     * entsteht, waere nach einem {@code /freimarken neuladen} mit neuen Zeilen immer noch
     * nicht da.
     */
    private void richteAngelnEin(World welt) {
        angelwache = Angelwache.ueberBukkit(weltschluessel(inselwelt), wirtschaft,
                new java.util.Random(), getLogger());
        getServer().getPluginManager().registerEvents(angelwache, this);
        getLogger().info("Angelgut aktiv in " + welt.key().asString() + " - "
                + Angelliste.rechenprobe(wirtschaft.werte().angeln())
                + " Der Tausch sitzt VOR der Zahlung, also bezahlt die Lohntafel den"
                + " getauschten Fang.");
    }

    /**
     * Prueft, ob jede Ladeneinheit ueberhaupt benutzbar ist.
     *
     * <p>Noetig aus demselben Grund wie {@link #pruefeTore}: Die Quader sind Zahlen in
     * einer Datei, und das Gelaende ist es nicht. {@code Ladenliste} prueft beim Lesen
     * Groesse, Ueberschneidung, Truhe-innerhalb und Weltgrenze - alles vier an den
     * ZAHLEN. Ob an der eingetragenen Stelle wirklich eine Truhe steht, sieht man nur in
     * der Welt, und bis zum 09.11.2026 sah es niemand: Die Klage kam erst beim taeglichen
     * Lauf, also fruehestens einen Tag nach dem ersten Mieter - und der hat dann Miete
     * gezahlt fuer einen Stand, in den er nichts legen kann.
     *
     * <p><b>Die Truhe ist die harte Bedingung</b>, denn ohne sie ist der Stand
     * unbenutzbar. Der leere Raum ist nur ein Hinweis: Eine Halle wird von Hand gebaut,
     * und was darin an Regalen und Mauern steht, ist Sache des Betreibers. Nur wenn GAR
     * NICHTS frei ist, liegt der Stand im Berg, und das ist wieder sicher falsch.
     *
     * <p>Gefragt wird ueber {@link Ladenware#inventarAn} - dieselbe Stelle, die der
     * taegliche Lauf fragt. Eine eigene Fassung hier meldete sonst einen Stand als in
     * Ordnung, den der Lauf nicht raeumen kann.
     */
    private void pruefeLadeneinheiten(World ladenweltOder) {
        for (Ladeneinheit einheit : ladenverzeichnis.alle()) {
            Block truhe = ladenweltOder.getBlockAt(einheit.truheX(), einheit.truheY(),
                    einheit.truheZ());
            if (Ladenware.inventarAn(truhe) == null) {
                getLogger().severe("Ladeneinheit \"" + einheit.name() + "\": bei "
                        + einheit.truheAlsText() + " steht keine Truhe (dort steht "
                        + truhe.getType() + "). Der Stand ist nicht benutzbar - ein"
                        + " Mieter zahlt Miete und kann nichts hineinlegen. Setz dort eine"
                        + " Kiste, ein Fass oder eine Redstonetruhe.");
                continue;
            }
            long frei = freieBloecke(ladenweltOder, einheit);
            if (frei == 0L) {
                getLogger().severe("Ladeneinheit \"" + einheit.name() + "\" ("
                        + einheit.bereich().alsText() + ") ist vollstaendig massiv - sie"
                        + " liegt im Berg, und niemand kommt hinein. Die Truhe steht, der"
                        + " Raum nicht.");
            } else {
                getLogger().info("Ladeneinheit \"" + einheit.name() + "\": Truhe bei "
                        + einheit.truheAlsText() + ", " + frei + " von "
                        + einheit.bereich().bloecke() + " Bloecken frei.");
            }
        }
    }

    /** Wie viele Bloecke dieses Quaders Luft sind - der Hinweis, nicht die Regel. */
    private long freieBloecke(World welt, Ladeneinheit einheit) {
        Quader bereich = einheit.bereich();
        long frei = 0L;
        for (int x = bereich.vonX(); x <= bereich.bisX(); x++) {
            for (int y = bereich.vonY(); y <= bereich.bisY(); y++) {
                for (int z = bereich.vonZ(); z <= bereich.bisZ(); z++) {
                    if (welt.getBlockAt(x, y, z).getType().isAir()) {
                        frei++;
                    }
                }
            }
        }
        return frei;
    }


    /**
     * Prueft, ob durch jedes Tor ueberhaupt jemand gehen kann.
     *
     * <p>Noetig, weil die Torquader Zahlen in einer Datei sind und das Gelaende nicht.
     * Die ausgelieferten Werte passen zu {@code art: flach} - dort liegt der Boden
     * ueberall auf y -61, und die Reihe steht auf y -60. Wer Altfurt gewachsen macht
     * oder die Quader verschiebt, hat eine Datei, die etwas anderes sagt als die Welt:
     * Die Tore liegen dann im Berg, in der Luft oder im Wasser. Am 18.11.2026 lagen
     * alle acht im Meer. Ohne diese Pruefung merkt man es erst, wenn jemand
     * durchgehen will und nichts passiert.
     *
     * <p>Was ein Tor begehbar macht, steht in {@link Ankunftspunkt#torklage} - dort und
     * nicht hier, damit es eine Probe dafuer geben KANN: FreimarkenPlugin ist ohne
     * laufenden Server nicht zu starten, der {@link Ankunftspunkt.Weltgriff} dagegen ist
     * eine Attrappe von drei Fragen. Hier bleibt, was nur das Plugin weiss - welche
     * Welten es gibt und wohin die Klage geht.
     */
    private void pruefeTore(World ankunftswelt) {
        var griff = Ankunftspunkt.griffAuf(ankunftswelt);
        torbuch.alle().forEach((welt, tor) -> {
            String klage = Ankunftspunkt.torklage(griff, tor.quader());
            if (klage != null) {
                getLogger().severe("Tor nach " + welt + " ("
                        + tor.quader().alsText() + "): " + klage);
            }
        });
    }

    /**
     * Der Vorgabe-Abgleich [09.12.2026, F7]: welche Schluessel der Jar-Vorgabe in der
     * config.yml fehlen - beim Start ins Protokoll, beim Neuladen in den Bericht. Die Datei
     * wird FRISCH gelesen, mit der Vorgabe dahinter - so, wie sie auf der Platte steht, und
     * nicht die laufende Konfiguration, die die Leser schon befragt haben. Dazu kommen die
     * geaenderten Vorgaben [F27, Merge 26]: Vorgabeabgleich.geaenderteVorgaben haengt je
     * Schluessel, den der Betreiber selbst traegt, eine Zeile "Vorgabe geaendert" an.
     */
    private java.util.Optional<String> vorgabeluecken() {
        org.bukkit.configuration.Configuration vorgabe = getConfig().getDefaults();
        if (vorgabe == null) {
            return java.util.Optional.empty();
        }
        org.bukkit.configuration.file.YamlConfiguration frisch =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File(getDataFolder(), "config.yml"));
        frisch.setDefaults(vorgabe);
        java.util.Optional<String> luecken = Vorgabeabgleich.zeile(frisch);
        // Fehlende Rechte eigener Teamrollen [F18]: nur Protokoll, nichts wird geschrieben.
        Vorgabeabgleich.fehlendeRollenrechte(frisch).forEach(getLogger()::warning);
        // Geaenderte Vorgaben [F27]: frisch gegen die Platte, an die Luecken angehaengt.
        java.util.List<String> zeilen = new java.util.ArrayList<>();
        luecken.ifPresent(zeilen::add);
        zeilen.addAll(Vorgabeabgleich.geaenderteVorgaben(getDataFolder().toPath()));
        return zeilen.isEmpty() ? java.util.Optional.empty()
                : java.util.Optional.of(String.join("\n  ", zeilen));
    }

    /**
     * Meldet jeden Katalogposten, der NICHT ANKOMMEN KANN [20.11.2026].
     *
     * <p>Zwei Faelle, und beide sind in der Pruefrunde zu Teil G gefunden worden:
     *
     * <p><b>Kein Gegenstand.</b> {@code potatoes} ist der Feldblock, {@code potato} der
     * Gegenstand - dasselbe bei {@code carrots}, {@code beetroots} und {@code water}. Der
     * Leser der {@code config.yml} kann das nicht fragen: {@code Material.isItem} greift
     * in Minecrafts Verzeichnis und wirft ohne laufenden Server, und die Proben des
     * Lesers laufen ohne. Die Lieferung sagt seit heute ab (KEIN PLATZ, vor der Zahlung,
     * siehe {@code Vorratshand.art}) - aber eine Absage, die der Betreiber nie liest,
     * laesst ihn den Fehler beim Spieler suchen.
     *
     * <p><b>Mehr Plaetze als ein Spieler hat.</b> Vierzig Musikscheiben sind vierzig
     * Lagerplaetze; die Stueckgrenze von {@link Muenzwerte#HOECHSTE_STUECKZAHL} laesst
     * sie durch, weil sie in Stueck rechnet. Ein solcher Posten stuende mit Preis in der
     * Tafel und antwortete auch bei leerem Rucksack "dir fehlt Platz".
     *
     * <p>Der Posten bleibt in beiden Faellen stehen, wie der ohne Wort: Wegfallen liesse
     * den Betreiber einen Katalog lesen, in dem seine Zeile einfach nicht ist.
     */
    private void nenneUnlieferbarePosten() {
        List<String> klagen = new ArrayList<>();
        for (Muenzwerte.Posten posten : wirtschaft.werte().muenzhaus().katalog()) {
            List<String> keinGegenstand = new ArrayList<>();
            int plaetze = 0;
            for (var zeile : posten.gegenstaende().entrySet()) {
                Material art = Material.matchMaterial(zeile.getKey());
                if (art == null || !art.isItem()) {
                    keinGegenstand.add(zeile.getKey());
                    continue;
                }
                int stapel = Math.max(1, art.getMaxStackSize());
                plaetze += (zeile.getValue() + stapel - 1) / stapel;
            }
            if (!keinGegenstand.isEmpty()) {
                klagen.add(posten.schluessel() + ": " + String.join(", ", keinGegenstand)
                        + " gibt es nur als Block und nicht als Gegenstand - der Posten"
                        + " sagt beim Kauf ab");
            }
            if (plaetze > Muenzwerte.LAGERPLAETZE) {
                klagen.add(posten.schluessel() + ": braucht " + plaetze
                        + " Lagerplaetze, ein Spieler hat " + Muenzwerte.LAGERPLAETZE
                        + " - der Posten ist auf Dauer unkaufbar");
            }
        }
        if (klagen.isEmpty()) {
            return;
        }
        getLogger().severe(klagen.size() + " Katalogposten koennen nicht ankommen: "
                + String.join(" | ", klagen) + ". Gepruefte Namen sind nicht genug -"
                + " entscheidend ist, ob ein Spieler den Gegenstand in die Hand nehmen"
                + " und tragen kann.");
    }

    /**
     * Meldet jeden Katalogposten, zu dem es kein Wort gibt [Teil G].
     *
     * <p>BEIM START und nicht beim ersten {@code /mark muenzhaus}: Sonst faellt es mitten
     * im Spiel auf, und zwar als Pfad in der Tafel eines Spielers.
     *
     * <p><b>Der Posten bleibt trotzdem kaufbar</b>, wie eine Herausforderung ohne Wort und
     * anders als ein Beruf ohne Wort (dort bleibt Freimarken aus). Der Grund steht in
     * {@link Muenzname}: Ein weggefallener Posten waere Kosmetik, die niemand mehr
     * bekommt, und der Spieler suchte den Fehler bei sich.
     *
     * <p>Hier und nicht in {@link Muenzliste}: Der Leser kennt die {@code config.yml}, und
     * ob es ein WORT gibt, weiss nur der Sprachstand.
     *
     * <p>Auch die KOSMETIK [Plan 15 Zeile 18a]: Sie benutzt dieselbe Familie, und beim
     * Titel ist das Wort der Titel selbst. Welche Posten genannt werden, rechnet
     * {@link Muenzname#ohneWort} - dort erreicht sie eine Probe.
     *
     * <p>UND NACH JEDEM NEULADEN: Ein Posten gilt sofort, und ohne die Pruefung dort
     * erfuehre der Betreiber erst beim Neustart, dass ein Wort fehlt.
     *
     * @param empfaenger wer neu geladen hat und die Zeile auch lesen soll; beim Start
     *                   {@link Audience#empty()} - dort steht sie im Protokoll
     */
    private void nennePostenOhneWort(Audience empfaenger) {
        List<String> ohneWort = Muenzname.ohneWort(wirtschaft.werte().muenzhaus(),
                pfad -> sprachstand.buch().saetze().containsKey(pfad));
        if (ohneWort.isEmpty()) {
            return;
        }
        String zeile = "Zu " + ohneWort.size() + " Muenzhausposten gibt es kein Wort: "
                + String.join(", ", ohneWort) + ". In der Sprachdatei fehlt je Zeile "
                + Muenzname.VORSILBE + "<name> - sprache-vorlage.yml zeigt, wie sie"
                + " aussieht. Kaufen laesst sich der Posten weiter; in der Tafel steht"
                + " bis dahin sein Pfad.";
        getLogger().severe(zeile);
        empfaenger.sendMessage(Component.text(zeile, NamedTextColor.RED));
    }

    /**
     * Meldet jede Rundgangsstation, zu der eine Sprachzeile fehlt [Teil D].
     *
     * <p>BEIM START und nicht beim ersten Schritt: Sonst faellt es mitten im Spiel auf,
     * und zwar als Pfad in der Zeile eines Spielers, der gerade ein Gebaeude betreten
     * hat.
     *
     * <p><b>Die Station bleibt trotzdem begehbar</b>, wie ein Katalogposten ohne Wort und
     * anders als ein Beruf ohne Wort (dort bleibt Freimarken aus). Der Grund steht in
     * {@link Stationssatz}: Eine weggefallene Station waere ein Rundgang, den niemand
     * abschliessen kann, und der Spieler suchte den Fehler bei sich.
     *
     * <p>Hier und nicht in {@link Rundgangsliste}: Der Leser kennt die
     * {@code config.yml}, und ob es einen SATZ gibt, weiss nur der Sprachstand. Drei
     * Stellen sagen diese Pruefung zu - {@code Stationssatz}, der Kommentar der
     * {@code config.yml} und die Rechenprobe des Lesers.
     */
    private void nenneStationenOhneWort() {
        List<String> ohneWort = new ArrayList<>();
        for (String station : rundgangsstationen.namen()) {
            for (Stationssatz.Teil teil : Stationssatz.Teil.values()) {
                String pfad = new Stationssatz(station, teil).pfad();
                if (!sprachstand.buch().saetze().containsKey(pfad)) {
                    ohneWort.add(pfad);
                }
            }
        }
        if (ohneWort.isEmpty()) {
            return;
        }
        getLogger().severe("Zu " + rundgangsstationen.anzahl() + " Rundgangsstationen"
                + " fehlen " + ohneWort.size() + " Sprachzeilen: "
                + String.join(", ", ohneWort) + ". Begehbar bleiben sie; bis dahin liest"
                + " ein Spieler dort den Pfad statt eines Satzes. sprache-vorlage.yml"
                + " zeigt im Abschnitt rundgang:, wie die Zeilen aussehen.");
    }

    /**
     * Nennt die Rangleiter - und was an ihr nicht wirkt.
     *
     * <p>Drei Saetze, und der zweite ist der wichtige: <b>Die Zahlen in der
     * {@code config.yml} sind eine Untergrenze fuer JEDEN.</b> {@code Rangzahl} nimmt die
     * hoechste Zahl aus Recht und Datei; solange dort die Buergerzahl steht, hebt die
     * Leiter nichts, und im Spiel sieht das genau aus wie ein kaputter Rang. Keine Probe
     * kann das fangen - es sind zwei Zeilen in zwei Abschnitten, und jede fuer sich ist
     * richtig.
     *
     * <p>Der dritte Satz faengt den Vertipper im Rechtenamen: Ein Rang, der
     * {@code laden.miete} vergibt, setzt es klaglos, und es fragt es nie jemand. Gefragt
     * wird die Rechteverwaltung des Servers, weil nur sie weiss, was angemeldet ist.
     */
    private void nenneRaenge() {
        var werte = wirtschaft.werte().raenge();
        getLogger().info(Rangliste.rechenprobe(werte));
        java.util.Map<String, Integer> untergrenzen = java.util.Map.of(
                "parzellen", wirtschaft.werte().hoechstzahl(),
                "gruppe", wirtschaft.werte().gruppenFelder(),
                "inseln", wirtschaft.werte().inseln().hoechstzahl(),
                "wolken", wirtschaft.werte().wolken().hoechstzahl(),
                "freistaedte", wirtschaft.werte().freistaedte().hoechstzahl(),
                "heimatpunkte", wirtschaft.werte().reisekosten().heimat().heimHoechstens(),
                "warps", wirtschaft.werte().reisekosten().heimat().warpHoechstens());
        Rangliste.wirkungslose(werte, untergrenzen).forEach(getLogger()::warning);
        var angemeldet = new java.util.TreeSet<String>();
        for (var recht : getServer().getPluginManager().getPermissions()) {
            angemeldet.add(recht.getName());
        }
        Rangliste.unbekannteRechte(werte, angemeldet).forEach(getLogger()::severe);
    }

    /**
     * Nennt die Teamrollen - und was an ihnen nicht wirkt (Schritt 16a Teil A).
     *
     * <p>Drei Saetze, und sie beantworten die drei Fragen, die ein Betreiber beim Start
     * zu den Rollen hat:
     * <ul>
     *   <li><b>Ist meine Datei angekommen?</b> Die Rechenprobe nennt jede Rolle mit der
     *       ZAHL ihrer Rechte. Wer "keine" liest, wo fuenf stehen sollten, sieht es
     *       sofort - und wer die Vorgabe des Programms bekommt, obwohl er eigene Rollen
     *       eingetragen hat, erkennt es an den Namen.</li>
     *   <li><b>Vergibt eine Rolle etwas, das es nicht gibt?</b> Ein vertipptes
     *       {@code blockbuchh} faellt sonst nirgends auf: Das Anhaengsel setzt jeden
     *       Namen klaglos, und es fragt es nie jemand. Gefragt wird die
     *       Rechteverwaltung des Servers, weil nur sie weiss, was angemeldet ist -
     *       dieselbe Linie wie bei den Raengen.</li>
     *   <li><b>Fehlt einer Rolle ihr Name?</b> Dann steht in {@code /team} ihr Pfad. Das
     *       ist eine Warnung und KEIN verweigerter Start, anders als bei einem Beruf:
     *       Ein Beruf steht einem Spieler im Zunfthaus vor der Nase, eine Rolle nur dem
     *       Betreiber in einer Verwaltungsliste. Ein Server, der wegen einer haesslichen
     *       Verwaltungsliste nicht startet, ist die schlechtere Antwort.</li>
     * </ul>
     */
    private void nenneTeam() {
        var werte = wirtschaft.werte().team();
        getLogger().info(Teamliste.rechenprobe(werte));
        var angemeldet = new java.util.TreeSet<String>();
        for (var recht : getServer().getPluginManager().getPermissions()) {
            angemeldet.add(recht.getName());
        }
        Teamliste.unbekannteRechte(werte, angemeldet).forEach(getLogger()::severe);
        List<String> ohneNamen = new ArrayList<>();
        for (String rolle : werte.schluessel()) {
            if (!sprachstand.buch().saetze().containsKey(new Teamrolle(rolle).pfad())) {
                ohneNamen.add(rolle);
            }
        }
        if (!ohneNamen.isEmpty()) {
            getLogger().warning("Zu " + ohneNamen.size() + " Teamrolle(n) fehlt die"
                    + " Sprachzeile: " + String.join(", ", ohneNamen) + ". Vergeben"
                    + " lassen sie sich weiter; in /team steht bis dahin ihr Pfad"
                    + " statt ihres Namens. sprache-vorlage.yml zeigt im Abschnitt"
                    + " team: rolle:, wie die Zeilen aussehen.");
        }
    }

    /**
     * Stuft beim Start jeden nach, dem mehr zusteht - und sagt, wie viele es waren.
     *
     * <p><b>Warum das bei JEDEM Start laeuft und nicht einmal</b> [19.11.2026]: Der Lauf
     * ist folgenlos, wenn alles stimmt - {@code Rangregel.aufstieg} geht nur nach oben,
     * und wer auf seiner Stufe steht, bekommt keinen Schreibzug. Ein Merker "schon
     * erledigt" waere darum Aufwand ohne Gegenwert, und es gibt in diesem Projekt auch
     * keinen fachlichen Merker, der einen Neustart ueberlebt. Dass er jedes Mal laeuft,
     * ist sogar der Gewinn: Er faengt den Spieler, der waehrend seiner Abwesenheit
     * aufstiegsreif wurde, und er zieht nach, wenn der Betreiber die Leiter aendert.
     *
     * <p>Die Zeile nennt die ZAHL der geprueften Spieler und nicht nur die der gehobenen.
     * Eine Meldung "0 nachgestuft" allein waere nicht von "es wurde gar nicht gelaufen" zu
     * unterscheiden - und genau das ist die Verwechslung, an der dieses Projekt schon
     * zweimal eine stumme Luecke hatte.
     */
    private void nenneNachstufung() {
        Aufstiegslauf.Ergebnis ergebnis = aufstiegslauf.nachstufung();
        if (ergebnis.geprueft() == 0) {
            getLogger().info("Nachstufung: niemand zu pruefen - es hat noch nie jemand"
                    + " gespielt, oder raenge.an ist aus.");
            return;
        }
        getLogger().info("Nachstufung: " + ergebnis.geprueft() + " Spieler geprueft, "
                + ergebnis.aufstiege().size() + " nachgestuft.");
        for (Aufstiegslauf.Aufstieg aufstieg : ergebnis.aufstiege()) {
            // JEDER einzeln und nicht nur die Zahl: Ein Rang ist das, woran Grenzen
            // haengen, und wer beim naechsten Start nachlesen will, WER gehoben wurde,
            // findet es sonst nirgends - die Tabelle traegt nur den neuen Stand.
            getLogger().info("  " + aufstieg.spieler() + ": " + aufstieg.vorher()
                    + " -> " + aufstieg.nachher() + ".");
        }
    }

    /**
     * Sagt beim Start, dass die Goldmark steht - und was sie noch nicht kann.
     *
     * <p>Eine Waehrung ohne Verbraucher ist genau die Gestalt, die dieses Projekt
     * mehrfach getroffen hat: gebaut, gruen geprueft, und niemand merkt etwas. Mit Teil E
     * sagte diese Zeile, dass es ueberhaupt keinen Weg zu Goldmark gibt; seit Teil F
     * nennt sie den EINEN, der es gibt - den Tausch. Was weiter fehlt, ist das Haus, das
     * sie ausgibt, und auch das steht hier: Ohne diese Zeile waere der Unterschied
     * zwischen "noch kein Verbraucher" und "falsch verdrahtet" von aussen nicht zu
     * sehen.
     *
     * <p>Genannt wird auch, WOHER ein Guthaben kommen kann. Das ist die Frage, die ein
     * Betreiber als erste stellt - seit Teil F ist der Tausch der eine Weg, und seit dem
     * 23.11.2026 kommt die Buchung von Hand dazu ({@code /freimarken goldgeld}, Plan 8.1s
     * zweite Quelle: Echtgeld). Beide muessen hier stehen: Wer nur den Tausch liest,
     * laesst einen Spieler 40.000 Mark tauschen, statt ihm 40 Goldmark gutzuschreiben -
     * der Rueckweg kostet ihn zwanzig Prozent. Und wer das Goldbuch prueft, haelt eine
     * Zeile {@code betreiber_goldgutschrift} sonst fuer einen Einbruch.
     *
     * <p><b>Die ZAHLEN des Tausches stehen hier nicht</b>, und das ist gemessen
     * [20.11.2026]: Sie stehen in der Rechenprobe des Lesers ({@code Wechselliste}),
     * und eine zweite Zeile daneben war im Startprotokoll wortgleich dieselbe. Der
     * Bericht des Lesers ist der richtige Ort, weil er auch bei {@code /freimarken
     * neuladen} erscheint - und eine Zahl ist am ehesten falsch, kurz nachdem
     * jemand sie geaendert hat.
     */
    private void nenneGoldmark() {
        getLogger().info("Goldmark: eigene Kasse, Startguthaben 0 - "
                + (fluechtig ? "FLUECHTIG, vergisst beim Neustart"
                        : "eigene Tabellen " + Kassentabellen.GOLDMARK.konten() + " und "
                                + Kassentabellen.GOLDMARK.buch())
                + ". Zu bekommen ist sie durch Tausch aus Mark"
                + " (/mark tauschen), von Hand vom Betreiber"
                + " (/freimarken goldgeld) oder aus dem Shop ohne Abo"
                + " (/freimarken freischaltung, /gutschein), ausgegeben wird sie im"
                + " Muenzhaus (/mark muenzhaus).");
    }


    /** Der Bau der Ankunftshaeuser - spaet, weil er die Blockmarken braucht [R61a]. */
    private Ankunftsbau ankunftsbau() {
        if (ankunftsbau == null) {
            ankunftsbau = new Ankunftsbau(new org.bukkit.NamespacedKey(this, "ankunftshaus"),
                    getServer().getStructureManager(), this::getResource, marken,
                    getLogger());
        }
        return ankunftsbau;
    }

    /**
     * Die Ankunftshaeuser [R61a]: setzen, wo sie fehlen, dann schuetzen. Vor
     * {@link #nenneSchlechteAnkunft}, damit jene die fertigen Punkte prueft.
     */
    private void richteAnkunftEin() {
        Map<World, Ankunftsort> haeuser = new LinkedHashMap<>();
        for (Ankunftshaus haus : Ankunftshaus.values()) {
            World welt = welten.get(haus.welt());
            Weltangabe angabe = angaben.get(haus.welt());
            if (welt == null || angabe == null) {
                continue;
            }
            if (!ankunftsliste.gilt(haus)) {
                getLogger().info("Ankunftshaus " + haus.welt() + " ist abgeschaltet"
                        + " (ankunft) - nichts gebaut, nichts geschuetzt."
                        + (ankunftsbau().steht(welt, haus) ? " Es steht aber noch: Bis es"
                                + " abgerissen ist, kommt man auf seinem Dach an." : ""));
                continue;
            }
            Ankunftshaus.Lage lage = Ankunftshaus.lage(angabe.art(), angabe.umgebung());
            ankunftsbau().richteEin(welt, haus, lage, ankunftsumgebung(welt, lage))
                    .ifPresent(ort -> haeuser.put(welt, ort));
        }
        ankunftsschutz = new Ankunftsschutz(haeuser, sprache);
        getServer().getPluginManager().registerEvents(ankunftsschutz, this);
        getServer().getScheduler().runTaskTimer(this, ankunftsschutz::takt, 20L, 20L);
        getLogger().info("Ankunftshaeuser: " + haeuser.size() + " stehen und sind geschuetzt.");
        richteWesenruheEin();
        richteAnkunftsfigurenEin(haeuser);
    }

    /** Heimreise und zufaelliges Feld [R61b] - ab richteReisenEin. */
    private Grundwahl grundwahl;
    /** "Weit hinaus" [R61b] - ab richteReisenEin. */
    private Weitreise weitreise;
    /** {@code /werder} - ab der Befehlsanmeldung, also nach dem Start. */
    private WerderBefehle werderBefehle;

    /** Farmwelten sind die mit gewachsenem Boden - das End nicht: ringsum ist Leere. */
    private boolean farmwelt(World welt) {
        for (Ankunftshaus haus : Ankunftshaus.values()) {
            Weltangabe angabe = angaben.get(haus.welt());
            if (angabe != null && welt.equals(welten.get(haus.welt()))) {
                Ankunftshaus.Lage lage = Ankunftshaus.lage(angabe.art(), angabe.umgebung());
                return lage == Ankunftshaus.Lage.GELAENDE || lage == Ankunftshaus.Lage.NETHER;
            }
        }
        return false;
    }

    /** Die Figuren in den Ankunftshaeusern und ihr Menue [R61b] - je stehendes Haus eine. */
    private void richteAnkunftsfigurenEin(Map<World, Ankunftsort> haeuser) {
        if (ortsmenues == null || ortsfiguren == null) {
            return;
        }
        Spaeter spaeter = (ticks, was) ->
                getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
        Dialogeingabe fenster = new Dialogeingabe(sprache, spaeter, getLogger()).mitSperre(this::adresssperre);
        Weltangabe heim = angaben.get(ankunftsweltName);
        ortsmenues.melde(Ankunftsfiguren.MENUE, new Ankunftsmenue(
                () -> befehle == null ? null : befehle.grund(),
                () -> werderBefehle == null ? null : werderBefehle.grund(),
                () -> java.util.Optional.ofNullable(wolkenbuch).map(wolke ->
                        new Ankunftsmenue.Wolken(wer -> wolke.inselnVon(
                                weltschluessel(wolkenwelt), wer), wolke::preis)),
                () -> java.util.Optional.ofNullable(freistadtbuch).map(stadtbuch ->
                        new Ankunftsmenue.Staedte(
                                wer -> stadtbuch.staedte(weltschluessel(freistadtwelt)).stream()
                                        .filter(stadt -> wer.equals(stadt.eigentuemer()))
                                        .map(Parzelle::name).toList(),
                                () -> verteiler == null ? List.of() : verteiler.namen(),
                                () -> wirtschaft.werte().reisekosten().preis(
                                        de.freimarken.kern.Reisekostenwerte.Weg.WARP_FREISTADT,
                                        "", ankunftsweltName),
                                stadtbuch::preis,
                                (wer, figur) -> Ankunftsmenue.frageStadtname(wer, figur,
                                        fenster, spaeter, ortsmenues::oeffneSeite))),
                figur -> weitreise != null && weitreise.gilt(welten.get(figur.welt())),
                ankunftsweltName, heim == null ? ankunftsweltName : heim.anzeige(), sprache),
                WarpBefehle.RECHT_REISEN);
        List<Figurenliste.Figur> figuren = new ArrayList<>();
        for (Ankunftshaus haus : Ankunftshaus.values()) {
            Ankunftsort ort = haeuser.get(welten.get(haus.welt()));
            if (ort != null) {
                figuren.add(Ankunftsfiguren.figur(haus, ort));
            }
        }
        getLogger().info("Figuren in den Ankunftshaeusern: " + ortsfiguren
                .stelleAnkunftsfiguren(figuren) + " von " + figuren.size()
                + " gestellt (die anderen beim Laden ihres Chunks).");
    }

    /** Keine wilden Wesen auf den Ankunftsfeldern und in der Markstadt [23.12.2026]. */
    private void richteWesenruheEin() {
        Map<World, de.freimarken.kern.Quader> felder = new LinkedHashMap<>();
        for (Ankunftshaus haus : Ankunftshaus.values()) {
            World welt = welten.get(haus.welt());
            Weltangabe angabe = angaben.get(haus.welt());
            if (welt != null && angabe != null && ankunftsliste.gilt(haus)) {
                Ankunftshaus.feld(Ankunftshaus.lage(angabe.art(), angabe.umgebung()),
                        wolken.plan()).ifPresent(feld -> felder.put(welt, feld));
            }
        }
        Wesenruhe wesenruhe = new Wesenruhe(felder, this::ohneWildeWesen);
        getServer().getPluginManager().registerEvents(wesenruhe, this);
        wesenruhe.raeumeGeladenes(welten.values());
        getServer().getScheduler().runTaskTimer(this, wesenruhe::takt, 40L, 40L);
        getLogger().info("Ohne wilde Wesen: die Ankunftsfelder von " + felder.keySet().stream()
                .map(welt -> welt.key().value()).toList() + " und ganz "
                + welten.values().stream().filter(this::ohneWildeWesen)
                .map(welt -> welt.key().value()).toList() + ".");
    }

    /** weltschutz.spielregeln: spawn_mobs false heisst, es erscheint gar nichts. */
    private boolean ohneWildeWesen(World welt) {
        return Boolean.FALSE.equals(weltschutzwerte.spielregeln()
                .getOrDefault(welt.key().value(), Map.of()).get("spawn_mobs"));
    }

    /** Ob dieser Ort im Schutz eines stehenden Ankunftshauses liegt. */
    private boolean imAnkunftshaus(Location ort) {
        return ankunftsschutz != null && ankunftsschutz.zustaendig(ort);
    }

    /** Wo ein Ankunftshaus stehen darf: im Ankunftsfeld seiner Welt, auf niemandes Boden. */
    private Ankunftsbau.Umgebung ankunftsumgebung(World welt, Ankunftshaus.Lage lage) {
        String schluessel = welt.key().asString();
        var rand = welt.getWorldBorder();
        return new Ankunftsbau.Umgebung() {
            @Override
            public boolean imBereich(int x, int z) {
                boolean feld = switch (lage) {
                    case RASTER -> buch.plan().feldBei(x, z)
                            == de.freimarken.kern.Rasterplan.Feld.PARZELLE
                            && buch.plan().parzelleX(x) == 0 && buch.plan().parzelleZ(z) == 0;
                    case INSEL -> {
                        Inselplan plan = Inselplan.hafenwerder();
                        yield plan.istAnkunftsinsel(plan.feldNummer(x), plan.feldNummer(z));
                    }
                    case WOLKE -> wolken.plan().istAnkunftsfeld(wolken.plan().feldNummer(x),
                            wolken.plan().feldNummer(z));
                    case STADTFELD -> {
                        Stadtfeldplan plan = Stadtfeldplan.freistaedte();
                        yield plan.istAnkunftsfeld(plan.feldNummer(x), plan.feldNummer(z));
                    }
                    case GELAENDE, NETHER, ENDE -> true;
                };
                return feld && rand.isInside(new Location(welt, x, 0, z));
            }

            @Override
            public boolean vergeben(int x, int z) {
                Zustaendigkeit wer = bauwelten.get(schluessel);
                return wer == null ? sicherungAn(schluessel, x, z).isPresent()
                        : wer.fuer(schluessel, x, z).isPresent();
            }
        };
    }

    /**
     * Nennt die Welten, in deren Erscheinungspunkt niemand stehen kann.
     *
     * <p>Und aendert ihn NICHT. Der Erscheinungspunkt ist die Entscheidung des Betreibers
     * und nach Plan 4.3 die einzige Wahrheit ueber den Ankunftsort; ein Programm, das ihn
     * verschiebt, verschiebt bei jedem Start, wo alle ankommen - unumkehrbar, weil der
     * alte Punkt danach nirgends mehr steht. Die Schranke ist hier die Hand des
     * Betreibers: eine Zeile zum Kopieren.
     */
    private void nenneSchlechteAnkunft() {
        for (World welt : welten.values()) {
            Location spawn = welt.getSpawnLocation();
            // Dieselbe Frage wie jede Reise: im Haus der Punkt selbst, sonst die Suche [R61a].
            var platz = Ankunftspunkt.ankunft(Ankunftspunkt.griffAuf(welt),
                    spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ(),
                    imAnkunftshaus(spawn));
            if (platz.isEmpty()) {
                getLogger().severe("In " + welt.key().asString() + " ist am"
                        + " Erscheinungspunkt " + spawn.getBlockX() + "/"
                        + spawn.getBlockZ() + " und " + Ankunftspunkt.RINGE
                        + " Ringe darum kein Platz zum Stehen. Dorthin fuehrt keine"
                        + " Reise.");
                continue;
            }
            var stand = platz.get();
            if (stand.x() != spawn.getBlockX() || stand.z() != spawn.getBlockZ()) {
                getLogger().warning("In " + welt.key().asString() + " taugt der"
                        + " Erscheinungspunkt " + spawn.getBlockX() + "/"
                        + spawn.getBlockY() + "/" + spawn.getBlockZ() + " nicht zum"
                        + " Stehen; Platz ist bei " + stand.x() + "/" + stand.y() + "/"
                        + stand.z() + ". Zum Uebernehmen: execute in "
                        + welt.key().asString() + " run setworldspawn " + stand.x() + " "
                        + stand.y() + " " + stand.z());
            }
        }
    }

    /**
     * Was jede Welt zum Vorgenerieren braucht - und wie weit sie ist.
     *
     * <p>Vorgeneriert wird mit Chunky, einem fremden Plugin. Dieser Befehl erzeugt keinen
     * Chunk; er rechnet die Zahlen aus, die Chunky braucht, und liest nach, was angekommen
     * ist. Der Grund steht in {@link Vorgenerierung}: Mitte und Radius sieht man nicht an,
     * und die Markstadt liegt um -3,5/-3,5 statt um den Spawn.
     */
    private void zeigeVorgenerierung(Audience empfaenger) {
        empfaenger.sendMessage(Component.text("Vorgenerierung", NamedTextColor.GOLD));
        if (welten.isEmpty()) {
            empfaenger.sendMessage(Component.text("Keine Welt gebaut.", NamedTextColor.RED));
            return;
        }
        for (Map.Entry<String, World> eintrag : welten.entrySet()) {
            World welt = eintrag.getValue();
            String schluessel = welt.key().asString();
            if (!vorzugenerieren(eintrag.getKey())) {
                empfaenger.sendMessage(Component.text(schluessel, NamedTextColor.YELLOW)
                        .append(Component.text(" - Leere, hier entsteht Gelaende erst,"
                                + " wenn jemand eine Insel nimmt. Nichts"
                                + " vorzugenerieren.", NamedTextColor.GRAY)));
                continue;
            }
            if (!Vorgenerierung.hatGrenze(welt)) {
                empfaenger.sendMessage(Component.text(schluessel, NamedTextColor.YELLOW)
                        .append(Component.text(" - keine Weltgrenze, also nichts"
                                + " Abgeschlossenes vorzugenerieren.", NamedTextColor.GRAY)));
                continue;
            }
            Chunkfeld feld = Vorgenerierung.feldVon(welt);
            var rand = welt.getWorldBorder();
            empfaenger.sendMessage(Component.text(schluessel, NamedTextColor.AQUA)
                    .append(Component.text(
                            "  " + feld.chunks() + " Chunks, " + feld.regionenImFeld()
                                    + " Regionen im Feld, Chunks " + feld.chunkVonX() + ".."
                                    + feld.chunkBisX() + " je Achse",
                            NamedTextColor.GRAY)));
            String name = Vorgenerierung.chunkyName(welt, getServer());
            if (name == null) {
                // Keine Zeile zum Kopieren ist besser als eine, die ins Leere laeuft oder
                // die falsche Welt trifft.
                empfaenger.sendMessage(Component.text(
                        "  Chunky findet diese Welt nicht ueber ihren Namen (" + welt.getName()
                                + ") - es gibt keinen Befehl dafuer.", NamedTextColor.RED));
            } else {
                empfaenger.sendMessage(Component.text("  " + Vorgenerierung.chunkyBefehl(
                        name, feld, rand.getCenter().getX(), rand.getCenter().getZ()),
                        NamedTextColor.WHITE));
            }
            // Die Stichprobe kommt von der Platte und damit nicht sofort. Sie wird
            // nachgeschoben, statt den Hauptfaden warten zu lassen.
            Vorgenerierung.stand(welt).thenAccept(stand -> getServer().getScheduler()
                    .runTask(this, () -> meldeStand(empfaenger, stand)));
        }
    }

    private void meldeStand(Audience empfaenger, Vorgenerierung.Stand stand) {
        String kopf = "  Stichprobe " + stand.welt() + ": " + stand.fertig() + " von 9";
        if (stand.siehtVollstaendigAus()) {
            empfaenger.sendMessage(Component.text(kopf + " erzeugt - sieht vorgeneriert aus"
                    + (stand.veraltet() ? ", aber veraltet" : ""),
                    stand.veraltet() ? NamedTextColor.YELLOW : NamedTextColor.GREEN));
            return;
        }
        empfaenger.sendMessage(Component.text(kopf + " erzeugt - NICHT vorgeneriert",
                NamedTextColor.RED));
        for (String luecke : stand.luecken()) {
            empfaenger.sendMessage(Component.text("    " + luecke, NamedTextColor.DARK_GRAY));
        }
    }

    /**
     * Ob diese Welt ueberhaupt etwas zu erzeugen hat.
     *
     * <p>Die Frage steht in {@link Weltangabe#vorzugenerieren}, und hier wird sie zum
     * Weltnamen gestellt - beide Stellen, die ueber das Vorgenerieren reden, muessen
     * dieselbe Antwort bekommen. Eine Welt ohne Angabe gilt als vorzugenerierend: Das
     * kann nicht vorkommen (die Welten entstehen aus den Angaben), und wenn doch, ist
     * die Mahnung die mildere Folge gegenueber einer stillschweigend uebergangenen Welt.
     */
    private boolean vorzugenerieren(String name) {
        Weltangabe angabe = angaben.get(name);
        return angabe == null || angabe.vorzugenerieren();
    }

    /**
     * Nennt beim Start die Welten, die nicht vorgeneriert sind.
     *
     * <p>Angestossen wird die Vorgenerierung nur auf Befehl [entschieden 02.11.2026] - und
     * damit braucht es diese Meldung, sonst ist der Befehl eine Moeglichkeit, auf die
     * niemand kommt. Plan Abschnitt 13 verlangt die Vorgenerierung vor dem ersten
     * Spielertag.
     *
     * <p>Eine Zeile und nicht acht: Acht Warnungen bei jedem Start liest nach drei Wochen
     * niemand mehr, und dann ist auch die neunte unsichtbar, die wirklich neu ist.
     *
     * <p>Veraltete Chunks bekommen ihre eigene Zeile. Sie sind das maschinell lesbare
     * Zeichen fuer einen Minecraft-Versionswechsel - und damit fuer den Kornmark-Reset,
     * den Plan Abschnitt 13 dann verlangt. Ohne diese Zeile muesste der Betreiber sich
     * erinnern.
     */
    private void nenneNichtVorgenerierte() {
        List<World> zuPruefen = welten.entrySet().stream()
                .filter(eintrag -> vorzugenerieren(eintrag.getKey()))
                .map(Map.Entry::getValue)
                .filter(Vorgenerierung::hatGrenze)
                .toList();
        if (zuPruefen.isEmpty()) {
            return;
        }
        // Erst alle Stichproben, dann EINE Meldung. Die Antworten kommen von der Platte
        // und damit in beliebiger Reihenfolge; nacheinander zu protokollieren ergaebe
        // wieder acht Zeilen, nur in zufaelliger Folge.
        var stichproben = zuPruefen.stream().map(Vorgenerierung::stand).toList();
        CompletableFuture.allOf(stichproben.toArray(CompletableFuture[]::new))
                .thenAccept(nichts -> {
                    List<String> fehlt = new ArrayList<>();
                    List<String> veraltet = new ArrayList<>();
                    for (var frage : stichproben) {
                        var stand = frage.join();
                        String kurz = stand.welt().replace(getName().toLowerCase(Locale.ROOT)
                                + ":", "");
                        if (!stand.siehtVollstaendigAus()) {
                            fehlt.add(kurz + " (" + stand.fertig() + "/9)");
                        } else if (stand.veraltet()) {
                            veraltet.add(kurz);
                        }
                    }
                    if (!fehlt.isEmpty()) {
                        getLogger().warning("Nicht vorgeneriert: " + String.join(", ", fehlt)
                                + " - /freimarken vorgenerieren nennt die Befehle dazu.");
                    }
                    if (!veraltet.isEmpty()) {
                        // DIE WELTEN AUS DER LISTE und nicht "Kornmark" als festes
                        // Wort [26.11.2026]: Seit der Vogtei gibt es zwei Farmwelten
                        // mit Reset, und die Vogtei fiel durch diese Zeile stumm
                        // durch. An ihrem Reset haengt die Begruendung, dass eine
                        // ablaufende Mitgliedschaft harmlos ist - dort bleibt kein
                        // Besitz, WEIL zurueckgesetzt wird.
                        List<String> zurueck = veraltet.stream()
                                .filter(kurz -> {
                                    Weltangabe angabe = angaben.get(kurz);
                                    return angabe != null && angabe.resetJeVersion();
                                })
                                .toList();
                        getLogger().warning("Veraltete Chunks: "
                                + String.join(", ", veraltet)
                                + " - erzeugt mit einer aelteren Minecraft-Fassung."
                                + (zurueck.isEmpty()
                                        ? " Keine davon ist eine Welt mit"
                                                + " reset-je-version - zurueckzusetzen"
                                                + " ist nichts (Plan Abschnitt 13)."
                                        : " Zuruecksetzen faellig fuer: "
                                                + String.join(", ", zurueck)
                                                + " (Plan Abschnitt 13)."));
                    }
                });
    }

    private void probe(Audience empfaenger, String was, int x, int y, int z) {
        String block = markstadt.getBlockAt(x, y, z).getType().name();
        empfaenger.sendMessage(Component.text("  " + was + " (" + x + "/" + y + "/" + z + "): ",
                        NamedTextColor.DARK_GRAY)
                .append(Component.text(block, NamedTextColor.AQUA)));
    }

    private void bringeZurParzelle(Audience empfaenger, int parzelleX, int parzelleZ) {
        if (markstadt == null) {
            empfaenger.sendMessage(Component.text("Die Markstadt fehlt.", NamedTextColor.RED));
            return;
        }
        if (!grenze.enthaeltParzelle(parzelleX, parzelleZ)) {
            empfaenger.sendMessage(Component.text(
                    "Parzellen gibt es nur von " + grenze.vonX() + "/" + grenze.vonZ()
                            + " bis " + grenze.bisX() + "/" + grenze.bisZ() + ".",
                    NamedTextColor.RED));
            return;
        }
        Location ziel = new Location(markstadt,
                plan.mitteX(parzelleX) + 0.5, Stadtboden.BODEN + 1,
                plan.mitteZ(parzelleZ) + 0.5);
        if (empfaenger instanceof Player spieler) {
            // Durch die Reise und nicht mit einem eigenen teleportAsync: Das war bis zum
            // 02.11.2026 der einzige Teleport ohne Standprobe, ohne Abklingzeit und ohne
            // Auswertung des Ergebnisses - und seit es /zurueck gibt, muesste er sich
            // ausserdem gemerkt werden, sonst fuehrt /zurueck an die Stelle davor.
            reise.fuehre(spieler, ziel, "Parzelle " + parzelleX + "/" + parzelleZ);
        } else {
            empfaenger.sendMessage(Component.text(
                    "Parzelle " + parzelleX + "/" + parzelleZ + " liegt bei "
                            + ziel.getBlockX() + "/" + ziel.getBlockZ()
                            + " (Ursprung " + plan.ursprungX(parzelleX) + "/"
                            + plan.ursprungZ(parzelleZ) + ")", NamedTextColor.GRAY));
        }
    }

    /**
     * Je BAUWELT eine Zustaendigkeit - abgeleitet aus {@code art:} in der config.yml.
     *
     * <p><b>Die Unterscheidung steht schon in der Datei</b> und wird hier nur
     * angewandt: {@code raster} hat Parzellen, {@code stadtfelder} hat Stadtfelder
     * und Grundstuecke, {@code inseln} und {@code wolken} haben Felder. {@code flach}
     * ist eine von Hand gebaute Welt ohne Einheiten - dort gibt es keine Grenze, und
     * die Grenzregel verbietet schlicht. {@code gewoehnlich} und {@code leer} sind
     * keine Bauwelten; dort greifen nur die weltweiten Regeln.
     *
     * <p><b>Der Switch hat KEIN default</b>, und das ist die tragende Zeile: Kommt
     * eine achte Weltart dazu, meldet der Uebersetzer diese Stelle. Mit einem
     * {@code default} waere die neue Art stumm keine Bauwelt - gebaut, eingetragen,
     * und ungeschuetzt.
     *
     * <p><b>Die Buecher werden erst im Ereignis gefragt</b>, nicht hier: Inselbuch,
     * Wolkenbuch, Freistadtbuch und Grundstuecksbuch entstehen spaeter im Start, die
     * Weltwache wird aber vorher angemeldet. Fehlt ein Buch - weil seine Welt nicht
     * da ist oder ihre Einrichtung scheiterte -, lautet die Antwort "niemandem", und
     * die Grenzregel greift dort nicht. Das ist die richtige Richtung: Ein Schutz,
     * der ohne Ablage raet, ist schlimmer als keiner.
     *
     * <p>Die ART der Einheit kommt aus der Zeile ({@code Parzelle.art()}) und nicht
     * aus einer Konstante: Markstadt, Freistaedte, Werder und Wolken teilen dasselbe
     * Lager. Nur das Grundstueck zaehlt in einer eigenen Tabelle - siehe
     * {@link de.freimarken.kern.Einheit}.
     */
    private Map<String, Zustaendigkeit> bauwelten(List<Weltangabe> angaben) {
        Map<String, Zustaendigkeit> karte = new LinkedHashMap<>();
        for (Weltangabe angabe : angaben) {
            Zustaendigkeit wer = switch (angabe.art()) {
                case RASTER -> (w, x, z) -> buch == null
                        ? java.util.Optional.<Einheit>empty()
                        : buch.zustaendigerBesitz(w, x, z)
                                .map(p -> new Einheit(p.art().schluessel(), p.id()));
                case STADTFELDER -> (w, x, z) -> freistadtbuch == null
                        ? java.util.Optional.<Einheit>empty()
                        : freistadtbuch.zustaendigeEinheit(w, x, z);
                case INSELN -> (w, x, z) -> inselbuch == null
                        ? java.util.Optional.<Einheit>empty()
                        : inselbuch.inselAn(w, x, z)
                                .map(p -> new Einheit(p.art().schluessel(), p.id()));
                case WOLKEN -> (w, x, z) -> wolkenbuch == null
                        ? java.util.Optional.<Einheit>empty()
                        : wolkenbuch.inselAn(w, x, z)
                                .map(p -> new Einheit(p.art().schluessel(), p.id()));
                case FLACH -> Zustaendigkeit.ganzGebauteWelt();
                // KEINE Bauwelt: In einer Farmwelt gehoert kein Block jemandem, und
                // eine leere Welt hat noch nichts. Wer dort keine Krater will,
                // traegt explosion ein - das gilt weltweit und braucht keinen Besitz.
                case GEWOEHNLICH, LEER -> null;
            };
            // DER RIEGEL GEGEN DAS AUSEINANDERLAUFEN: Zwei Stellen entscheiden
            // ueber dieselbe Sache - der Switch darueber (welche Art bekommt
            // welche Zustaendigkeit) und Weltangabe.Art.hatBauland (wo der Leser
            // eine Grenzregel stehen laesst). Driften sie auseinander, laesst der
            // Leser die Regel stehen und die Wache wendet sie nie an - stumm.
            //
            // GEWORFEN und nicht geklagt: Das ist ein Fehler im Plugin und keine
            // Eingabe des Betreibers.
            if ((wer != null) != angabe.art().hatBauland()) {
                throw new IllegalStateException("Die Weltart " + angabe.art()
                        + " sagt hatBauland=" + angabe.art().hatBauland()
                        + ", bekommt in bauwelten() aber "
                        + (wer == null ? "KEINE" : "eine")
                        + " Zustaendigkeit. Die zwei Stellen muessen dasselbe"
                        + " sagen, sonst laesst der Leser eine Grenzregel stehen,"
                        + " die nie angewandt wird.");
            }
            if (wer != null) {
                karte.put(weltschluessel(angabe.name()), wer);
            }
        }
        return Map.copyOf(karte);
    }

    // --- Bahn A [08.12.2026, R0] ----------------------------------------------------------

    /** Baut Bahn A beim Start - einmal, nach richteSteuerEin. */
    private void richteBahnAEin() {
        richteSpurenEin();
        richteWappenEin();
        richteAuftraegeEin();
        richteStiftertafelEin();
        richteAuftragstafelEin();
        richteVerteilerEin();
        richteVorratEin();
        // DAS MENUE DES WAPPENMEISTERS [09.12.2026, A6]: NUR hier gemeldet. Ortsmenues
        // entsteht einmal in richteFigurenEin (vorher); das Neuladen baut es nicht neu, ein
        // zweites melde wuerfe "schon gemeldet". Die Seite liest Werte und Entwurf je Klick.
        // Die Bannermuster fragt die Registry EINMAL hier; fehlt eins, klagt der Start und
        // das Menue blendet die Form aus.
        if (ortsmenues != null) {
            Wappenbanner<org.bukkit.block.banner.PatternType> muster =
                    Wappenbanner.ausRegistry();
            muster.klagen().forEach(getLogger()::severe);
            Wappenmenue wappenmenue = new Wappenmenue(wappenbuch, () -> wappenwerte,
                    sprache::goldmark, sprache::wort, muster, getLogger()::severe,
                    new Wappensperre(uhr::millis, getLogger()::severe));
            ortsmenues.melde("wappenrolle", wappenmenue
                    .alsOrtsseite(this::eigeneWelt, sprache, muster), WAPPEN_RECHT);
            // DAS SCHILDWAPPEN [A18]: der Knopf beim Ruestungsschmied, dieselben Muster.
            if (schmiedBefehle != null) {
                schmiedBefehle.gibWappenschild(new Wappenschild(wappenbuch, () -> wappenwerte,
                        sprache::goldmark, wappenmenue, getLogger()::severe),
                        Wappenschild.ueberBukkit(muster, sprache));
            }
        }
        // Die Marke des Wappenbanners ueberlebt Setzen und Abbauen [A12, Pruefer 11 Befund 2];
        // ohne Bedingung wie die Werkstattwache - sonst laeuft die Kopiersperre ins Leere.
        getServer().getPluginManager().registerEvents(new Wappenbannerwache(), this);
        // Die Buendnisse [A39] - nach den Freistaedten.
        richteBuendnisseEin();
    }

    /**
     * Uebernimmt die neu gelesene Datei fuer Bahn A - im Neuladen nach der Wirtschaft.
     *
     * @return je geaendertem Wert eine Zeile "wappen.schluessel: alt -> neu" bzw.
     *         "auftraege.schluessel: alt -> neu" fuer die Antwort des Neuladens (Lehre
     *         pfad-braucht-neuladezeile), dazu die Klagen und Fehlt-Zeilen beider Leser
     *         [A10, F10 Offen 2]; leer, wenn gleich und ohne Klage
     */
    private List<String> uebernimmBahnA(org.bukkit.configuration.ConfigurationSection datei) {
        Wappenliste.Ergebnis wappen = Wappenliste.ausKonfiguration(datei);
        wappen.klagen().forEach(getLogger()::severe);
        List<String> zeilen = Wappenliste.neuladezeilen(wappenwerte, wappen.werte());
        wappenwerte = wappen.werte();
        // Das Auftragsbrett [A10]: die GELTENDE Handelsgebuehr - die Wirtschaft ist schon
        // uebernommen. Sie dient nur der Klage; die hoehere rechnet das Buch je Aufruf.
        Auftragsliste.Ergebnis auftraege = Auftragsliste.ausKonfiguration(datei,
                wirtschaft.werte().spielerhandel().gebuehrProzent());
        auftraege.klagen().forEach(getLogger()::severe);
        zeilen = new java.util.ArrayList<>(zeilen);
        zeilen.addAll(Auftragsliste.neuladezeilen(auftragswerte, auftraege.werte()));
        auftragswerte = auftraege.werte();
        zeilen.addAll(leserzeilen(wappen.klagen(), wappen.bericht()));
        zeilen.addAll(leserzeilen(auftraege.klagen(), auftraege.bericht()));
        // Die Stufen der Stiftertafel [A23]: neu gelesen, die Tafel gleich neu gestellt.
        java.util.List<String> tafelklagen = new java.util.ArrayList<>();
        java.util.List<String> tafelstufen = Stiftertafel.stufen(datei, tafelklagen);
        tafelklagen.forEach(getLogger()::severe);
        zeilen.addAll(Stiftertafel.neuladezeilen(stiftertafelStufen, tafelstufen));
        zeilen.addAll(leserzeilen(tafelklagen, java.util.List.of()));
        stiftertafelStufen = tafelstufen;
        if (stiftertafel != null) {
            stiftertafel.erneuereJetzt();
        }
        // Die Zeilen der Auftragstafel [A27]: neu gelesen, die Tafel gleich neu gestellt.
        java.util.List<String> auftragstafelKlagen = new java.util.ArrayList<>();
        int auftragstafelNeu = Auftragstafel.zeilenzahl(datei, auftragstafelKlagen);
        auftragstafelKlagen.forEach(getLogger()::severe);
        zeilen.addAll(Auftragstafel.neuladezeilen(auftragstafelZeilen, auftragstafelNeu));
        zeilen.addAll(leserzeilen(auftragstafelKlagen, java.util.List.of()));
        auftragstafelZeilen = auftragstafelNeu;
        Auftragstafel brettafel = auftragstafel;
        if (brettafel != null) {
            brettafel.erneuereJetzt();
        }
        // Die Verbrauchsware [A31]: neu gelesen, gilt ab dem naechsten Kauf.
        Vorratsliste.Ergebnis vorrat = Vorratsliste.ausKonfiguration(datei);
        vorrat.klagen().forEach(getLogger()::severe);
        zeilen.addAll(Vorratsliste.neuladezeilen(vorratswerte, vorrat.werte()));
        zeilen.addAll(leserzeilen(vorrat.klagen(), vorrat.bericht()));
        vorratswerte = vorrat.werte();
        // Die Buendnisse [A39]: neu gelesen, gilt ab der naechsten Tat.
        Buendnisliste.Ergebnis buendnisse = Buendnisliste.ausKonfiguration(datei);
        buendnisse.klagen().forEach(getLogger()::severe);
        zeilen.addAll(Buendnisliste.neuladezeilen(buendniswerte, buendnisse.werte()));
        zeilen.addAll(leserzeilen(buendnisse.klagen(), buendnisse.bericht()));
        buendniswerte = buendnisse.werte();
        return zeilen;
    }

    /**
     * Was ein Leser der Bahn A in die Antwort des Neuladens gibt [A10, F10 Offen 2]: jede
     * Klage und jede Zeile "steht nicht in deiner config.yml" - nicht nur ins Protokoll.
     * Die Rechenprobe bleibt draussen, sonst hiesse jedes Neuladen "Uebernommen".
     */
    private static List<String> leserzeilen(List<String> klagen, List<String> bericht) {
        List<String> zeilen = new java.util.ArrayList<>();
        klagen.forEach(k -> zeilen.add("Klage: " + k));
        bericht.stream().filter(b -> b.contains(" steht nicht in deiner config.yml"))
                .forEach(b -> zeilen.add("Hinweis: " + b));
        return zeilen;
    }

    // BAHN-H44-METHODEN (Auktion, H44b) ------------------------------------------------

    /**
     * Die einfache Auktion [12.12.2026, H44b]: {@code auktionen:} lesen, das Haus bauen
     * (MariaAuktionen bzw. Speicher, die Treuhand auf DEMSELBEN Konto wie das Auftragsbrett,
     * das Abholfach, der Datenbankzug), Marktgebuehr aus {@code spielerhandel}, die
     * Zweitkonten-Erkennung, der Abrechnungstakt (gleich nach dem Start, dann jede Minute)
     * und das Menue des Auktionators ({@code menue: auktion}).
     */
    private void richteAuktionEin() {
        Auktionsliste.Ergebnis liste = Auktionsliste.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        auktionswerte = liste.werte();
        if (abholablage == null) {
            getLogger().severe("Auktionen: kein Abholfach - ohne Zustellweg bleibt die Auktion"
                    + " zu; /auktion sagt \"gestoert\".");
            return;
        }
        de.freimarken.kern.Treuhand treuhand;
        de.freimarken.kern.Auktionsablage ablage;
        if (datenbank != null) {
            // Dasselbe Treuhandkonto (Treuhand.KONTO) wie das Auftragsbrett - nur ein
            // zweiter Zugriff darauf, kein zweites Konto.
            treuhand = new de.freimarken.kern.Treuhand(new MariaKasse(datenbank, 0L));
            ablage = new de.freimarken.daten.MariaAuktionen(datenbank);
        } else {
            treuhand = new de.freimarken.kern.Treuhand(new SpeicherKasse(0L));
            ablage = new de.freimarken.kern.SpeicherAuktionen();
            getLogger().warning("Und die AUKTIONEN: Auktionen und Gebote liegen nur im"
                    + " Speicher - nach einem Neustart sind sie weg.");
        }
        de.freimarken.kern.Auktionshaus neu = new de.freimarken.kern.Auktionshaus(ablage,
                kasse, treuhand, abholablage, zug);
        neu.gibWerte(auktionswerte, wirtschaft.werte().spielerhandel().gebuehrProzent());
        neu.gibZweitkonten((einsteller, bieter) -> wirtschaft.werte().zweitkonten().an()
                && adressablage().teilen(einsteller).stream()
                        .anyMatch(e -> e.spieler().equals(bieter)));
        auktionshaus = neu;
        auktionTakt = getServer().getScheduler().runTaskTimer(this, this::auktionTakt,
                20L, 1_200L);
        if (ortsmenues == null) {
            getLogger().severe("Auktionen: kein Ortsmenue - der Auktionator bleibt stumm;"
                    + " /auktion geht weiter.");
            return;
        }
        ortsmenues.melde("auktion", new Auktionmenue(() -> auktionshaus, sprache,
                uhr::instant).alsOrtsseite(), AuktionBefehle.RECHT);
    }

    /**
     * {@code auktionen:} neu lesen [H44b] - und die Marktgebuehr IMMER neu geben: Sie kann
     * sich in {@code spielerhandel:} geaendert haben, ohne dass {@code auktionen:} es tat.
     */
    private List<String> uebernimmAuktion(org.bukkit.configuration.ConfigurationSection datei) {
        Auktionsliste.Ergebnis neu = Auktionsliste.ausKonfiguration(datei);
        neu.klagen().forEach(getLogger()::severe);
        List<String> zeilen = new java.util.ArrayList<>(
                Auktionsliste.neuladezeilen(auktionswerte, neu.werte()));
        zeilen.addAll(leserzeilen(neu.klagen(), neu.bericht()));
        auktionswerte = neu.werte();
        de.freimarken.kern.Auktionshaus h = auktionshaus;
        if (h != null) {
            h.gibWerte(auktionswerte, wirtschaft.werte().spielerhandel().gebuehrProzent());
        }
        return zeilen;
    }

    /**
     * Ein Schlag der Abrechnung [H44b]: faellige Auktionen schliessen; Ansage an Einsteller
     * und Gewinner, wenn sie da sind (sonst liegt die Ware im Abholfach, und der
     * Beitrittshinweis des Abholfachs sagt es). GESTOERT ist eine Protokollzeile mit dem
     * Fehlertyp; der naechste Schlag versucht es wieder.
     */
    private void auktionTakt() {
        de.freimarken.kern.Auktionshaus h = auktionshaus;
        if (h == null) {
            return;
        }
        try {
            for (de.freimarken.kern.Auktionshaus.Abschluss a : h.rechneAb(uhr.instant())) {
                de.freimarken.kern.Auktion x = a.auktion();
                String ware = x.ware().beschriftung();
                switch (a.ende()) {
                    case VERKAUFT -> {
                        getLogger().info("Auktion " + x.kennung() + ": verkauft an "
                                + x.bieter() + " fuer " + x.gebot() + ", Gebuehr "
                                + a.gebuehr() + ".");
                        sendeAuktion(x.einsteller(), sprache.bau(AuktionSatz.ENDE_VERKAUFT,
                                1L, Einsatz.von("ware", ware).mit("gebot",
                                        sprache.betrag(x.gebot())).mit("gebuehr",
                                        sprache.betrag(a.gebuehr()))));
                        sendeAuktion(x.bieter(), sprache.bau(AuktionSatz.ENDE_GEWONNEN, 1L,
                                Einsatz.von("ware", ware).mit("gebot",
                                        sprache.betrag(x.gebot()))));
                    }
                    case ZURUECK -> sendeAuktion(x.einsteller(), sprache.bau(
                            AuktionSatz.ENDE_ZURUECK, 1L, Einsatz.von("ware", ware)));
                    case VERALTET -> { }
                    case GESTOERT -> getLogger().warning("Auktion " + x.kennung()
                            + ": Abrechnung gestoert ("
                            + a.fehler().map(f -> f.getClass().getSimpleName() + " - "
                                    + f.getMessage()).orElse("?")
                            + ") - der naechste Schlag versucht es wieder.");
                }
            }
        } catch (RuntimeException fehler) {
            getLogger().warning("Auktionen: Abrechnung gestoert ("
                    + fehler.getClass().getSimpleName() + ") - der naechste Schlag versucht"
                    + " es wieder.");
        }
    }

    /** Zeilen an einen Spieler, wenn er da ist - sonst an niemanden. */
    private void sendeAuktion(java.util.UUID wer, List<Component> zeilen) {
        if (wer == null) {
            return;
        }
        org.bukkit.entity.Player da = getServer().getPlayer(wer);
        if (da != null && da.isOnline()) {
            zeilen.forEach(da::sendMessage);
        }
    }

    /** Beendet den Abrechnungstakt [H44b] - im Abschalten. */
    private void beendeAuktion() {
        if (auktionTakt != null) {
            auktionTakt.cancel();
            auktionTakt = null;
        }
    }

    /** Beendet die Laeufe der Bahn A - im Abschalten, vor allem anderen Abbau. */
    private void beendeBahnA() {
        beendeSpuren();
        if (verteiler != null) {
            verteiler.beende();
            verteiler = null;
        }
        if (stiftertafel != null) {
            stiftertafel.beende();
            stiftertafel = null;
        }
        Auftragstafel brettafel = auftragstafel;
        auftragstafel = null;
        if (brettafel != null) {
            brettafel.beende();
        }
        if (auftragTaktLauf != null) {
            auftragTaktLauf.cancel();
            auftragTaktLauf = null;
        }
    }

    /**
     * Pfeil-, Flug- und Reitspur [08.12.2026, E7] und die Aura im Stand [R55 A55]: zwei
     * Laeufe je Tick und ihre Zuhoerer.
     *
     * <p>Der Kosmetikstand entsteht erst NACH den Bahnen (in richteSpielzeitEin weiter
     * unten) - darum bekommen Takt und Wache ihn als Lieferanten, der beim Aufruf liest.
     * Die Werte kommen ebenso aus der geltenden Wirtschaft: Ein Neuladen wirkt im naechsten
     * Tick, ohne dass uebernimmBahnA etwas tun muss. Die Rennleitung fragt der Takt nur bei
     * in-rennen: false, und null heisst "faehrt nicht". Den Stillstand der Aura misst der
     * Takt an derselben stetigen Uhr wie die Spurwache.
     */
    private void richteSpurenEin() {
        Spurtakt spurtakt = new Spurtakt(() -> kosmetikstand,
                () -> wirtschaft.werte().muenzhaus().kosmetik(), () -> spurhand,
                this::weltschluessel, getServer()::getPlayer, wer -> {
                    Rennleitung leitung = rennleitung;
                    return leitung != null && leitung.faehrt(wer);
                }, () -> System.nanoTime() / 1_000_000L, getLogger());
        Pfeilwache pfeilwache = new Pfeilwache(() -> kosmetikstand,
                () -> wirtschaft.werte().muenzhaus().kosmetik(), () -> spurhand,
                this::weltschluessel, getServer()::getEntity, getServer()::getPlayer,
                getLogger());
        getServer().getPluginManager().registerEvents(spurtakt, this);
        getServer().getPluginManager().registerEvents(pfeilwache, this);
        spurtaktLauf = getServer().getScheduler().runTaskTimer(this, spurtakt, 1L, 1L);
        pfeilwacheLauf = getServer().getScheduler().runTaskTimer(this, pfeilwache, 1L, 1L);
        getLogger().info("Kosmetik: Pfeil-, Flug-, Reitspur und Aura angemeldet.");
    }

    /** Stoppt die Laeufe der Spuren - die Zuhoerer nimmt das Abschalten des Plugins mit. */
    private void beendeSpuren() {
        if (spurtaktLauf != null) {
            spurtaktLauf.cancel();
            spurtaktLauf = null;
        }
        if (pfeilwacheLauf != null) {
            pfeilwacheLauf.cancel();
            pfeilwacheLauf = null;
        }
    }

    /**
     * DIE WAPPENROLLE [08.12.2026, E6, J6]: Ablage, Buch und Steuersperre. Die Werte auch
     * beim Neuladen (uebernimmBahnA). Das Menue meldet richteBahnAEin (A6).
     */
    private void richteWappenEin() {
        de.freimarken.kern.Wappenablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaWappen(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherWappen();
            getLogger().warning("Und die WAPPENROLLE: eingetragene Wappen liegen nur im"
                    + " Speicher - nach einem Neustart sind sie weg, die bezahlten Goldmark"
                    + " ebenso.");
        }
        Wappenliste.Ergebnis liste = Wappenliste.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        wappenwerte = liste.werte();
        wappenbuch = new de.freimarken.kern.Wappenbuch(ablage, goldkasse, () -> wappenwerte,
                uhr::instant);
        wappenbuch.gibSteuersperre(steuerweiche);
        stadtwappenAblage = ablage; // E14 (Fremdzeile A): das Stadtwappen endet mit der Stadt
    }

    /**
     * DAS AUFTRAGSBRETT [09.12.2026, E8, A9]: Treuhand (eigene Kasse mit Startguthaben 0,
     * Bauart der Stadtkasse), Ablage, Buch mit Steuersperre, der Ablauf-Lauf (EIGENER Takt,
     * minuetlich, im Hauptfaden wie der Bankfach-Takt) und das Menue am Kontorschreiber.
     */
    private void richteAuftraegeEin() {
        de.freimarken.kern.Treuhand treuhand;
        de.freimarken.kern.Auftragsablage ablage;
        if (datenbank != null) {
            treuhand = new de.freimarken.kern.Treuhand(new MariaKasse(datenbank, 0L));
            ablage = new de.freimarken.daten.MariaAuftraege(datenbank);
        } else {
            treuhand = new de.freimarken.kern.Treuhand(new SpeicherKasse(0L));
            ablage = new de.freimarken.kern.SpeicherAuftraege();
            getLogger().warning("Und das AUFTRAGSBRETT: Auftraege und Treuhand liegen nur im"
                    + " Speicher - nach einem Neustart sind sie weg, die hinterlegten"
                    + " Belohnungen ebenso.");
        }
        // Die Werte aus auftraege: [A10] - beim Start wie beim Neuladen (uebernimmBahnA).
        Auftragsliste.Ergebnis liste = Auftragsliste.ausKonfiguration(getConfig(),
                wirtschaft.werte().spielerhandel().gebuehrProzent());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        auftragswerte = liste.werte();
        // Jede Tat des Buchs stoesst die Auftragstafel an - gebremst [A27].
        auftragsbuch = new de.freimarken.kern.Auftragsbuch(ablage, kasse, treuhand,
                Auftragstafel.mitAnstoss(zug, this::stosseAuftragstafelAn, getLogger()),
                () -> auftragswerte,
                () -> wirtschaft.werte().spielerhandel().gebuehrProzent(), uhr::instant);
        auftragsbuch.gibSteuersperre(steuerweiche);
        // Ein neuer Streit geht ueber den BESTEHENDEN Meldungsweg ans Team [A13].
        auftragsbuch.gibStreitmelder(this::meldeStreit, getLogger()::warning);
        // Verdienst-Ereignis auftragsbau [J44]: der Nehmer eines abgenommenen Dienstes.
        auftragsbuch.gibAbnahmehaken(a -> verdieneEreignis(a.nehmer(),
                getServer().getPlayer(a.nehmer()), "auftragsbau"));
        // Verdienst-Ereignis vorratshaltung [J44-Behebung]: wer einen Lieferauftrag mit
        // Ware aus verdienst.vorrat erfuellt (die letzte Lieferung).
        auftragsbuch.gibErfuellungshaken((lieferer, a) -> {
            if (istVorratsauftrag(a.muster())) {
                verdieneEreignis(lieferer, getServer().getPlayer(lieferer), "vorratshaltung");
            }
        });
        auftragTaktLauf = getServer().getScheduler().runTaskTimer(this, this::auftragTakt,
                1_200L, 1_200L);
        if (ortsmenues == null || abholablage == null) {
            getLogger().severe("Auftragsbrett: kein Ortsmenue oder Abholfach - der"
                    + " Kontorschreiber bleibt stumm.");
            return;
        }
        Spaeter auftragSpaeter = (ticks, was) ->
                getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
        Ortsmenues auftragmenues = ortsmenues;
        Auftragmenue menue = new Auftragmenue(auftragsbuch, abholablage, uhr::instant,
                sprache::betrag, Auftragmenue::bildVon, auftragBote, getLogger()::severe);
        // Der Beitrittshinweis fuer abwesende Geber [A10]: MONITOR, hier in richteBahnAEin
        // angemeldet - also nach der Steuerwache und vor den Hinweisen der Bahn B.
        getServer().getPluginManager().registerEvents(new Auftragwache(menue), this);
        ortsmenues.melde("auftragsbrett", menue.alsOrtsseite(this::eigeneWelt, sprache,
                new Dialogeingabe(sprache, auftragSpaeter, getLogger()).mitSperre(this::adresssperre), auftragSpaeter,
                auftragmenues::oeffneSeite), AUFTRAG_RECHT);
    }

    /**
     * Ein Schlag des Auftrags-Ablaufs: abgelaufene Auftraege schliessen, den Rest an den
     * Geber. Ist er da, eine Zeile; sonst still (der Beitrittshinweis kommt mit A10).
     */
    private void auftragTakt() {
        de.freimarken.kern.Auftragsbuch buch = auftragsbuch;
        if (buch == null) {
            return;
        }
        try {
            for (de.freimarken.kern.Auftragsbuch.Ergebnis e : buch.ablaufen(uhr.instant())) {
                de.freimarken.kern.Auftrag a = e.auftrag();
                String wer = a == null ? "-" : "Auftrag " + a.id() + " von " + a.geber();
                switch (e.bescheid()) {
                    case GUT -> {
                        getLogger().info("Auftragsbrett " + wer + ": abgelaufen, "
                                + e.betrag() + " zurueck.");
                        org.bukkit.entity.Player da = getServer().getPlayer(a.geber());
                        if (da != null && da.isOnline()) {
                            sprache.bau(AuftragSatz.AN_GEBER_ABGELAUFEN, 1L,
                                    Einsatz.von("nr", a.id()).mit("betrag",
                                            sprache.betrag(e.betrag())))
                                    .forEach(da::sendMessage);
                            // Erst nach dem Senden; sonst bleibt die Marke fuer den
                            // Beitritt (Auftragwache) [A10].
                            buch.gelesen(a.id(), a.geber(), a.zustand());
                        }
                        // Der Nehmer eines angenommenen Dienstes [A26]: live, sonst Beitritt.
                        Auftragmenue.nehmerNachAblauf(buch, auftragBote, a);
                    }
                    case VERALTET, NICHT_OFFEN -> getLogger().info("Auftragsbrett " + wer
                            + ": inzwischen geaendert - der naechste Lauf sieht es neu.");
                    default -> getLogger().severe("Auftragsbrett " + wer + ": Ablauf "
                            + e.bescheid() + " (" + e.betrag() + ") - vielleicht gebucht,"
                            + " der naechste Lauf liest neu.");
                }
            }
            // Die Abnahmefrist der Dienste [A12]: zahlt ueber Auftragsbuch.abnehmen; die
            // Hinweise sind Zustand (geber_ungelesen, nehmer_ungelesen), hier nur das Protokoll.
            for (de.freimarken.kern.Auftragsbuch.Ergebnis e : buch.abnahmefrist(uhr.instant())) {
                de.freimarken.kern.Auftrag a = e.auftrag();
                String wer = a == null ? "-" : "Dienst " + a.id() + " von " + a.geber();
                switch (e.bescheid()) {
                    case GUT -> {
                        getLogger().info("Auftragsbrett " + wer + ": Abnahmefrist"
                                + " vorbei, " + e.betrag() + " an " + a.nehmer() + ".");
                        // Beide Seiten live, sonst die Marke beim Beitritt [A27, Pruefer 25].
                        Auftragmenue.nachAbnahmefrist(buch, auftragBote, sprache::betrag, a);
                    }
                    case VERALTET, NICHT_OFFEN -> getLogger().info("Auftragsbrett " + wer
                            + ": inzwischen geaendert - der naechste Lauf sieht es neu.");
                    default -> getLogger().severe("Auftragsbrett " + wer + ": Abnahme "
                            + e.bescheid() + " (" + e.betrag() + ") - vielleicht gebucht,"
                            + " der naechste Lauf liest neu.");
                }
            }
        } catch (RuntimeException fehler) {
            getLogger().severe("Auftragsbrett: Ablauf gestoert - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
        }
    }

    /**
     * Ein neuer Streit um einen Dienst wird eine Meldung [A13] - ueber die Meldeablage (der
     * bestehende Weg, kein eigener INSERT; nicht ueber das Meldebuch, dessen Abklingzeit eine
     * Streitmeldung schlucken wuerde). Ort: auftraege.welt und auftraege.brett aus der
     * Bauseite, sonst der Spawn der ersten Welt. Ein Wurf geht ans Auftragsbuch zurueck.
     */
    private void meldeStreit(java.util.UUID melder, java.util.UUID betroffener, String grund) {
        Meldeablage ablage = meldeablage;
        if (ablage == null) {
            throw new IllegalStateException("kein Meldewesen");
        }
        String weltname = getConfig().getString("auftraege.welt", "");
        List<Integer> brett = getConfig().getIntegerList("auftraege.brett");
        if (weltname.isBlank() || brett.size() != 3) {
            Location spawn = getServer().getWorlds().get(0).getSpawnLocation();
            sageStreitAn(ablage.lege(melder, betroffener, grund, spawn.getWorld().getName(),
                    spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ(), uhr.instant()));
            return;
        }
        sageStreitAn(ablage.lege(melder, betroffener, grund, weltname, brett.get(0),
                brett.get(1), brett.get(2), uhr.instant()));
    }

    /**
     * Die Ansage an das anwesende Team [A14, Pruefer 13] - DIESELBE Naht wie eine Meldung
     * per /melden (MeldeBefehle.sageAn, leerer Satz = keine Ansage). Die Meldung liegt da
     * schon: ein Wurf hier bleibt im Protokoll und geht NICHT ans Auftragsbuch zurueck.
     */
    private void sageStreitAn(de.freimarken.kern.Meldung neue) {
        try {
            meldeBefehle().sageAn(neue);
        } catch (RuntimeException fehler) {
            getLogger().warning("Streitmeldung " + neue.nummer() + ": Ansage ans Team ging"
                    + " nicht - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage());
        }
    }

    /**
     * DIE STIFTERTAFEL [A23, A8]: Ort {@code mitgliedschaft.stiftertafel} vom Installer, Welt
     * der Spendenhalle. Der erste Schlag nach einer Sekunde stellt sie - dann sind auch die
     * Mitgliedsablagen da (richteBahnCEin laeuft nach dieser Methode).
     */
    private void richteStiftertafelEin() {
        java.util.List<String> klagen = new java.util.ArrayList<>();
        stiftertafelStufen = Stiftertafel.stufen(getConfig(), klagen);
        java.util.Optional<de.freimarken.kern.Rennstrecke.Punkt> ort =
                Jagdliste.aushang(getConfig(), Stiftertafel.PFAD_ORT, klagen);
        klagen.forEach(getLogger()::severe);
        if (ort.isEmpty()) {
            return;
        }
        String weltname = bundesprojektliste == null ? null : bundesprojektliste.welt();
        Stiftertafel neu = new Stiftertafel(weltname == null ? null : eigeneWelt(weltname),
                ort.get(), () -> mitgliedseinstellungen,
                wer -> mitgliedsablage == null ? java.util.List.of()
                        : mitgliedsablage.gueltige(wer, uhr.instant()),
                () -> stiftertafelStufen, sprache, Spielername::von, getLogger(), uhr);
        if (!neu.hatTafel()) {
            getLogger().severe("Stiftertafel: Ort eingetragen, aber die Welt " + weltname
                    + " ist nicht geladen - keine Tafel.");
            return;
        }
        stiftertafel = neu;
        getServer().getPluginManager().registerEvents(stiftertafel, this);
        neu.gibLauf(getServer().getScheduler().runTaskTimer(this, neu::schlag, 20L, 1_200L));
    }

    /**
     * DER VERTEILER [E43n, Nutzerentscheid 11.11./12.12.2026]: Tafel mit den oeffentlichen
     * Freistaedten auf dem Ankunftsfeld; Ort {@code freistaedte.verteiler} als Abstand zum
     * Erscheinungspunkt. Ohne Eintrag, Welt oder Buch keine Tafel.
     */
    private void richteVerteilerEin() {
        java.util.List<String> klagen = new java.util.ArrayList<>();
        int[] abstand = Verteiler.abstand(getConfig(), klagen);
        if (ankunftsliste.gilt(Ankunftshaus.FREISTAEDTE)) {
            abstand = Verteiler.nebenDerTuer(abstand);
        }
        klagen.forEach(getLogger()::severe);
        org.bukkit.World welt = welten.get(freistadtwelt);
        if (abstand == null || welt == null || freistadtbuch == null) {
            return;
        }
        Verteiler neu = new Verteiler(welt, weltschluessel(freistadtwelt), abstand,
                () -> freistadtbuch, sprache, getLogger(), uhr, Platzfeuerwerk.nebenfaden(this));
        verteiler = neu;
        getServer().getPluginManager().registerEvents(verteiler, this);
        neu.gibLauf(getServer().getScheduler().runTaskTimer(this, neu::schlag, 40L, 1_200L));
    }

    /**
     * DIE AUFTRAGSTAFEL [A27]: Ort {@code auftraege.tafel} und Welt {@code auftraege.welt}
     * vom Installer - fehlt eins, still keine Tafel. Der erste Schlag nach einer Sekunde
     * stellt sie; danach liest der Zeitgeber gebremst, eine Tat am Brett stoesst an.
     */
    private void richteAuftragstafelEin() {
        java.util.List<String> klagen = new java.util.ArrayList<>();
        auftragstafelZeilen = Auftragstafel.zeilenzahl(getConfig(), klagen);
        java.util.Optional<de.freimarken.kern.Rennstrecke.Punkt> ort =
                Jagdliste.aushang(getConfig(), Auftragstafel.PFAD_ORT, klagen);
        klagen.forEach(getLogger()::severe);
        // Dieselbe Welt wie die Streitmeldung (meldeStreit) - fuer die Tafel nur beim Start.
        String weltname = getConfig().getString("auftraege.welt", "");
        de.freimarken.kern.Auftragsbuch buch = auftragsbuch;
        if (ort.isEmpty() || weltname == null || weltname.isBlank() || buch == null) {
            return;
        }
        org.bukkit.World welt = eigeneWelt(weltname);
        if (welt == null) {
            getLogger().severe("Auftragstafel: Ort eingetragen, aber die Welt " + weltname
                    + " ist nicht geladen - keine Tafel.");
            return;
        }
        Auftragstafel neu = new Auftragstafel(welt, ort.get(), buch::offene,
                () -> auftragstafelZeilen, Auftragmenue::bildVon, sprache::betrag, sprache,
                getLogger(), uhr);
        auftragstafel = neu;
        getServer().getPluginManager().registerEvents(auftragstafel, this);
        neu.gibLauf(getServer().getScheduler().runTaskTimer(this, neu::schlag, 20L, 1_200L));
    }

    /** Der Anstoss nach einer Tat des Auftragsbuchs [A27] - ohne Tafel nichts. */
    private void stosseAuftragstafelAn() {
        Auftragstafel brettafel = auftragstafel;
        if (brettafel != null) {
            brettafel.anstoss();
        }
    }

    /** [A37] Die Drosselzeiten - erst beim ersten Gebrauch gebaut ({@link #drosselzeiten()}). */
    private de.freimarken.kern.Drosselablage drosselzeiten;

    /**
     * [11.12.2026, A37] Die EINE Drosselablage fuer den Ausruf-Abstand und die Festdrossel:
     * MariaDB, sonst Speicher (mit Warnzeile). Beim ersten Gebrauch gebaut - so gleich, welche
     * Bahn zuerst fragt.
     */
    private synchronized de.freimarken.kern.Drosselablage drosselzeiten() {
        if (drosselzeiten == null) {
            if (datenbank != null) {
                drosselzeiten = new de.freimarken.daten.MariaDrossel(datenbank);
            } else {
                drosselzeiten = new de.freimarken.kern.SpeicherDrossel();
                getLogger().warning("Und die DROSSELZEITEN: Ausruf-Abstand und Fest-Drossel"
                        + " liegen nur im Speicher - nach einem Neustart beginnen sie neu.");
            }
        }
        return drosselzeiten;
    }

    /**
     * Die Freistadt am Standort des Spielers [K48] - EINE Stelle fuer die Befehle des
     * Muenzhauses und das Menue "Meine Kosmetik". Das Freistadtbuch wird beim Aufruf
     * gelesen (es entsteht spaeter als die Befehle, und ohne Freistaedtewelt gar nicht).
     */
    private java.util.Optional<de.freimarken.kern.Parzelle> stadtAn(
            org.bukkit.entity.Player spieler) {
        return freistadtbuch == null ? java.util.Optional.empty()
                : freistadtbuch.stadtAn(spieler.getWorld().key().asString(),
                        spieler.getLocation().getBlockX(),
                        spieler.getLocation().getBlockZ());
    }

    /**
     * Die Verbrauchsware [10.12.2026, A31, A7 Stufe 2]: Werte aus vorrat:, Ablage (MariaDB
     * oder Speicher), der Kauf auf DERSELBEN Goldkasse und demselben Zug wie Kosmetik und
     * Verzierung, die Steuerschuld, und das Menue des Vorratshaendlers (menue: vorrat).
     */
    private void richteVorratEin() {
        Vorratsliste.Ergebnis liste = Vorratsliste.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        vorratswerte = liste.werte();
        de.freimarken.kern.Vorratsablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaVorrat(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherVorrat();
            getLogger().warning("Und der VORRAT: Ladungen liegen nur im Speicher - nach einem"
                    + " Neustart sind sie weg.");
        }
        de.freimarken.kern.Vorratskauf vorratskaufNeu = new de.freimarken.kern.Vorratskauf(
                new de.freimarken.kern.Vorratsbuch(ablage, uhr::instant), goldkasse, zug,
                () -> vorratswerte, () -> wirtschaft.werte().muenzhaus().an());
        vorratskaufNeu.gibSteuersperre(steuerweiche);
        vorratskauf = vorratskaufNeu;
        if (ortsmenues == null) {
            getLogger().severe("Vorrat: kein Ortsmenue - der Vorratshaendler bleibt stumm;"
                    + " /vorrat geht weiter.");
            return;
        }
        ortsmenues.melde("vorrat", new Vorratmenue(() -> vorratskauf, sprache,
                new Kosmetikmenue(() -> kosmetikhausFuerAusbau, sprache), this::stadtAn)
                .alsOrtsseite(), VorratBefehle.RECHT);
    }

    /**
     * Die Welten, in denen Kosmetik-Feuerwerk zuendet - als SCHLUESSEL, dieselbe Liste wie
     * beim Beitrittsfeuerwerk (kosmetik.feuerwerk.welten), beim Gebrauch gefragt.
     */
    private java.util.Set<String> feuerwerkswelten() {
        return new Weltabbild(this::weltschluessel).schluessel(
                wirtschaft.werte().muenzhaus().kosmetik().feuerwerk().welten());
    }

    /**
     * Konfetti aus dem Vorrat [A33] - die EINE Stelle fuer Rennziel und Jagdabschluss: Ort wie
     * das Feuerwerk, Schalter, eine Ladung. Der Kauf wird beim Wurf gefragt. [A34]
     * {@code nurFuerIhn}: nur der Spieler sieht es (Jagd), sonst alle in der Naehe (Rennziel).
     */
    private void wirfKonfetti(Player wer, boolean nurFuerIhn) {
        new Konfettiwurf(() -> vorratskauf, this::feuerwerkswelten, getLogger()).amZiel(wer,
                nurFuerIhn);
    }

    /**
     * DIE BUENDNISSE [11.12.2026, A39]: buendnisse: lesen, Ablage (MariaBuendnisse mit
     * Datenbank, sonst Speicher), Buch, Stadtende-Haken und {@code /buendnis} samt Chat. Am
     * Ende von richteBahnAEin - die Freistaedte stehen dann.
     */
    private void richteBuendnisseEin() {
        Buendnisliste.Ergebnis gelesen = Buendnisliste.ausKonfiguration(getConfig());
        gelesen.klagen().forEach(getLogger()::severe);
        gelesen.bericht().forEach(getLogger()::info);
        buendniswerte = gelesen.werte();
        if (freistadtbuch == null) {
            getLogger().info("Buendnisse: ohne Freistaedte nicht eingerichtet.");
            return;
        }
        de.freimarken.kern.Buendnisablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaBuendnisse(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherBuendnisse();
            getLogger().warning("Buendnisse: ohne Datenbank nur im Speicher - nach einem"
                    + " Neustart sind alle Buendnisse fort.");
        }
        de.freimarken.kern.Buendnisbuch neu = new de.freimarken.kern.Buendnisbuch(ablage,
                kasse, zug, () -> buendniswerte, uhr::instant);
        neu.gibSteuersperre(steuerweiche);
        // Die dauerhaften Einladungen [J42]: ein Lesefehler kostet nur die alten Einladungen.
        try {
            neu.ladeEinladungen();
        } catch (RuntimeException fehler) {
            getLogger().severe("Buendnisse: offene Einladungen nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - es geht ohne sie weiter.");
        }
        // DIE BUENDNISKASSE [C40]: dieselbe Kasse wie die Stadtkassen (Startguthaben 0);
        // gibKasse setzt auch den Verteiler der Aufloesung.
        neu.gibKasse(new de.freimarken.kern.Buendniskasse(stadtkasse,
                konto -> freistadtbuch.staedte(freistadtBefehle == null ? ""
                        : freistadtBefehle.weltschluessel()).stream()
                        .filter(s -> konto.equals(s.kasse())).findFirst()));
        buendnisbuch = neu;
        // ABGELAUFENE EINLADUNGEN IM TAKT [B43] - nicht nur beim Start und beim Einladen.
        // Jede Minute, aber zur Ablage nur, wenn eine abgelaufen ist.
        getServer().getScheduler().runTaskTimer(this, () -> {
            try {
                neu.raeumeAbgelaufeneAb();
            } catch (RuntimeException fehler) {
                getLogger().warning("Buendnisse: abgelaufene Einladungen nicht abgeraeumt ("
                        + fehler.getClass().getSimpleName() + ") - der naechste Takt"
                        + " versucht es wieder.");
            }
        }, 1_200L, 1_200L);
        // DAS STADTENDE [A39]: Aufgabe, Raeumung und Verfall nehmen die Stadt im selben Zug
        // aus ihrem Buendnis - ein EIGENER Haken, gibStadtende gehoert den Festen.
        freistadtbuch.gibBuendnisende(neu::stadtEndetImZug);
        buendnisBefehle = new BuendnisBefehle(() -> buendnisbuch, () -> freistadtbuch,
                () -> freistadtBefehle == null ? "" : freistadtBefehle.weltschluessel(),
                sprache,
                wer -> strafwache == null ? List.of()
                        : strafwache.absageFuerChat(wer, Spielername.von(wer)),
                // isEnabled wie in der Messwache: runTask auf einem abgeschalteten Plugin
                // wuerfe im Chatfaden beim Herunterfahren [A39, Pruefer].
                aufgabe -> {
                    if (isEnabled()) {
                        getServer().getScheduler().runTask(this, aufgabe);
                    }
                },
                () -> getServer().getOnlinePlayers(), getLogger(),
                // Die Messstelle entsteht erst beim Anmelden der Befehle - spaet lesen.
                wer -> {
                    Messstelle stelle = messstelle;
                    if (stelle != null) {
                        stelle.melde(wer, de.freimarken.kern.Lebenszeichen.SPRECHEN);
                    }
                });
        // DER BUENDNIS-TELEPORTER [C40]: derselbe Weg wie /warp freistadt - spaet gelesen.
        buendnisBefehle.gibReise((spieler, stadt) -> {
            WarpBefehle warp = warpBefehle;
            if (warp != null) {
                warp.reiseInStadt(spieler, stadt);
            }
        });
        getServer().getPluginManager().registerEvents(buendnisBefehle, this);
    }

    // BAHN-A-METHODEN: neue Methoden direkt UEBER dieser Zeile

    // --- Bahn B [08.12.2026, R0] ----------------------------------------------------------

    /** Baut Bahn B beim Start - einmal, nach richteSteuerEin. Leer bis zur ersten Runde. */
    private void richteBahnBEin() {
        richteHausmieteEin();
        richteHausmenueEin();
        richteHaushinweiseEin();
        richteAusbauEin();
        richteHeiratEin();
    }

    /**
     * Uebernimmt die neu gelesene Datei fuer Bahn B - im Neuladen nach der Wirtschaft. Die
     * Zeilen nennen geaenderte Hauswerte und die Klagen des Lesers [B10, F10 Offen 2].
     */
    private List<String> uebernimmBahnB(org.bukkit.configuration.ConfigurationSection datei) {
        Hausliste.Ergebnis liste = Hausliste.ausKonfiguration(datei);
        liste.klagen().forEach(getLogger()::severe);
        List<String> zeilen = Hausliste.neuladezeilen(hauswerte, liste.werte());
        zeilen.addAll(Hausliste.klagezeilen(liste));
        zeilen.addAll(Hausliste.fehltzeilen(liste));
        hauswerte = liste.werte();
        // heirat: [B39] - je geaendertem Wert eine Zeile, dazu die Klagen.
        Heiratliste.Ergebnis heirat = Heiratliste.ausKonfiguration(datei);
        heirat.klagen().forEach(getLogger()::severe);
        zeilen.addAll(Heiratliste.neuladezeilen(ehewerte, heirat.werte()));
        zeilen.addAll(heirat.klagen());
        ehewerte = heirat.werte();
        return zeilen;
    }

    /** Beendet die Laeufe der Bahn B - im Abschalten, vor allem anderen Abbau. */
    private void beendeBahnB() {
        if (ausbauTakt != null) {
            ausbauTakt.cancel();
            ausbauTakt = null;
        }
        if (ausbauSchreiber != null) {
            // Was schon gemerkt ist, kommt noch in die Datenbank.
            ausbauSchreiber.shutdown();
            try {
                if (!ausbauSchreiber.awaitTermination(10,
                        java.util.concurrent.TimeUnit.SECONDS)) {
                    getLogger().severe("Rueckbau-Journal: der Schreibfaden ist nach 10 Sekunden"
                            + " nicht fertig - offene Zeilen fehlen nach dem Neustart.");
                    // Was noch wartet, faellt weg [F13, Pruefer 11 Befund 3]; nach close()
                    // baut die Datenbank ihm ohnehin keine Verbindung mehr.
                    ausbauSchreiber.shutdownNow();
                }
            } catch (InterruptedException unterbrochen) {
                ausbauSchreiber.shutdownNow();
                Thread.currentThread().interrupt();
            }
            ausbauSchreiber = null;
        }
        // DANACH seine eigene Verbindung [F12, last-0], und erst in onDisable die Datenbank.
        if (datenbank != null) {
            datenbank.schliesseSchreibverbindung();
        }
    }

    /**
     * DIE HAUSMIETE [08.12.2026, D1]: Ablage, Buch, Steuersperre und der Wochenlauf im
     * Bankfach-Takt. {@code hausmiete.haeuser} NUR BEIM START; die Spielwerte auch beim
     * Neuladen. Befehle und Tuerschild kommen in B1b/B2.
     */
    private void richteHausmieteEin() {
        de.freimarken.kern.Hausablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaHausmiete(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherHausmiete();
            // Ein eigenstaendiger Satz [B3, Befund 4]: Die Zeile steht im Protokoll allein.
            getLogger().warning("Speicherbetrieb: Die HAUSMIETE (Vertraege, Kautionen,"
                    + " Hausschulden) liegt nur im Speicher - nach einem Neustart sind sie weg, die bezahlte"
                    + " Miete und die Kaution ebenso.");
        }
        Hausliste.Ergebnis liste = Hausliste.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        hauswerte = liste.werte();
        Hausliste.Orte orte = Hausliste.orte(getConfig());
        orte.klagen().forEach(getLogger()::severe);
        de.freimarken.kern.Hausverzeichnis.Ergebnis geprueft =
                de.freimarken.kern.Hausverzeichnis.pruefe(orte.haeuser(),
                        hauswerte.stufen().keySet(), ladenverzeichnis.alle());
        geprueft.klagen().forEach(getLogger()::severe);
        hausverzeichnis = geprueft.verzeichnis();
        getLogger().info("Hausmiete: " + hausverzeichnis.anzahl() + " Haeuser im Verzeichnis."
                + " NUR BEIM START gelesen.");
        hausbuch = new de.freimarken.kern.Hausbuch(ablage, kasse, zug, () -> hauswerte,
                () -> hausverzeichnis, uhr::instant, () -> wirtschaft.werte().zeit().zone());
        hausbuch.gibSteuersperre(steuerweiche);
        String hauswelt = getConfig().getString(Hausliste.PFAD_WELT, "");
        if (hauswelt.isBlank()) {
            if (hausverzeichnis.anzahl() > 0) {
                getLogger().severe("Hausmiete: " + Hausliste.PFAD_WELT + " fehlt - die"
                        + " Haeuser stehen ohne Hausschutz (Tueren und Truhen wie die Stadt).");
            }
        } else {
            try {
                hausschutz = new Hausschutz(hausbuch, weltschluessel(hauswelt), sprache,
                        getLogger());
            } catch (IllegalArgumentException fehler) {
                getLogger().severe("Hausmiete: " + Hausliste.PFAD_WELT + " '" + hauswelt
                        + "' ist kein Weltname - die Haeuser stehen ohne Hausschutz.");
            }
        }
        hausBefehle = new HausBefehle(hausbuch, sprache, getLogger(), name -> {
            org.bukkit.OfflinePlayer p = getServer().getOfflinePlayerIfCached(name);
            return p == null ? null : p.getUniqueId();
        }, id -> getServer().getOfflinePlayer(id).getName(), getServer()::getPlayer);
        // Der Heimweg [B7]: Reise liest erst beim Aufruf (sie entsteht womoeglich spaeter).
        hausBefehle.gibHeimreise(() -> reise, this::eigeneWelt);
        if (bankfachBefehle != null) {
            bankfachBefehle.gibMitlaeufer(this::hausTakt);
        } else {
            getLogger().severe("Hausmiete: kein Bankfach-Takt - der Wochenlauf der Hausmiete"
                    + " laeuft nicht.");
        }
    }

    /** Ein Schlag des Wochenlaufs der Hausmiete - im Bankfach-Takt, je Posten eine Zeile. */
    private void hausTakt() {
        de.freimarken.kern.Hausbuch buch = hausbuch;
        if (buch == null) {
            return;
        }
        for (de.freimarken.kern.Hausbuch.Posten p : buch.imTakt()) {
            de.freimarken.kern.Hausvertrag v = p.vertrag();
            String wer = v == null ? "-" : v.mieter() + " Haus " + v.haus();
            switch (p.ausgang()) {
                case BEZAHLT -> getLogger().info("Hausmiete " + wer + ": Miete gebucht, "
                        + p.betrag() + ".");
                case GESPERRT -> getLogger().info("Hausmiete " + wer + ": Miete "
                        + (de.freimarken.kern.Hausbuch.GRUND_STEUERSCHULD.equals(p.grund())
                                ? "wegen Steuerschuld nicht weitergezahlt" : "fehlt")
                        + " - gesperrt, offen " + p.betrag() + ".");
                case GERAEUMT -> getLogger().info("Hausmiete " + wer + ": nach "
                        + v.ausfaelle() + " Wochen Sperre geraeumt, Hausschuld "
                        + p.betrag() + ".");
                case BEENDET -> getLogger().info("Hausmiete " + wer + ": gekuendigt und"
                        + " beendet, Kaution zurueck: " + p.betrag() + ".");
                case VERALTET -> getLogger().info("Hausmiete " + wer + ": inzwischen"
                        + " geaendert - der naechste Lauf sieht es neu.");
                default -> getLogger().severe("Hausmiete " + wer + ": " + p.ausgang()
                        + " (" + p.grund() + ") - der naechste Takt versucht es wieder.");
            }
            // Der Anwesende erfaehrt Sperre, Raeumung und Vertragsende sofort [B2]; wer fehlt,
            // sieht den Stand in /haus.
            HausBefehle befehle = hausBefehle;
            if (befehle != null) {
                befehle.melde(p);
            }
        }
    }

    /**
     * DAS HAUSMENUE [09.12.2026, B5]: der Hausverwalter (Figur mit {@code menue: haus}) und
     * das Tuerschild. NUR BEIM START: Ortsmenues entsteht einmal, ein zweites melde wirft -
     * darum steht es hier und nicht in uebernimmBahnB.
     */
    private void richteHausmenueEin() {
        HausBefehle befehle = hausBefehle;
        if (ortsmenues == null || befehle == null) {
            return;
        }
        Hausseiten hausseiten = new Hausseiten(befehle, sprache, this::eigeneWelt);
        // Erfolg/Absage einer Tat [B21] - die Klaenge der Ortsmenues, frisch je Tat.
        hausseiten.gibKlaenge(() -> figurenklaenge);
        // Das Namensschild [B7]: ein EIGENES Eingabefenster (zustandslos, kein Listener),
        // nur an der Instanz am Hausverwalter und Tuerschild.
        Spaeter hausSpaeter = (ticks, was) ->
                getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
        Ortsmenues hausmenues = ortsmenues;
        hausseiten.gibEingabe(new Dialogeingabe(sprache, hausSpaeter, getLogger()).mitSperre(this::adresssperre),
                hausSpaeter, hausmenues::oeffneSeite);
        ortsmenues.melde("haus", hausseiten, HausBefehle.RECHT);
        // Die Hausschuld auch beim Kaemmerer [B6] - dieselbe Naht, eigene Instanz (zustandslos).
        Hausseiten kaemmererseiten = new Hausseiten(befehle, sprache, this::eigeneWelt);
        kaemmererseiten.gibKlaenge(() -> figurenklaenge);
        ortsmenues.gibHausschuld(kaemmererseiten);
        String hauswelt = getConfig().getString(Hausliste.PFAD_WELT, "");
        org.bukkit.World welt = hauswelt.isBlank() ? null : eigeneWelt(hauswelt);
        if (welt == null) {
            return;
        }
        Hausschildwache hausschildwache = new Hausschildwache(welt,
                () -> hausverzeichnis, (wer, haus) -> {
                    Figurenliste.Figur figur = ortsfiguren == null ? null
                            : ortsfiguren.figuren().stream()
                                    .filter(f -> "haus".equals(f.menue()))
                                    .findFirst().orElse(null);
                    if (figur == null || !ortsmenues.oeffneSeite(wer, figur,
                            Hausseiten.HAUS + haus)) {
                        // Ohne Hausverwalter die Chatkarte - derselbe Stand wie /haus.
                        befehle.liste(wer).forEach(wer::sendMessage);
                    }
                }, befehle.buch()::vertrag, befehle::spielername, sprache, getLogger());
        getServer().getPluginManager().registerEvents(hausschildwache, this);
        // Das Weltschild [B6]: EIN Nachzug im Hausbuch fuer alle Wege, dann einmal alle.
        befehle.buch().gibNachzug(hausschildwache::setzeSchildtext);
        hausschildwache.gibWappen(hauswappen(welt, befehle.buch()::vertrag));
        // Ein neues Wappen haengt sofort am Haus [B18]: der Rueckruf der Wappenrolle zieht
        // jedes Haus des Traegers ueber setzeSchildtext nach (Hauptfaden: Menueklick).
        de.freimarken.kern.Wappenbuch rolle = wappenbuch;
        if (rolle != null) {
            rolle.gibRueckruf(Hausschildwache.wappenNeu(befehle.buch()::vertraege,
                    hausschildwache::setzeSchildtext, getLogger()));
        }
        hausschildwache.setzeAlle();
    }

    /**
     * DIE BEITRITTSHINWEISE DER HAUSMIETE [09.12.2026, B8]: Ablage ins Hausbuch, Wache beim
     * Beitritt. Ohne Datenbank im Speicher (nach einem Neustart weg).
     */
    private void richteHaushinweiseEin() {
        HausBefehle befehle = hausBefehle;
        if (hausbuch == null || befehle == null) {
            return;
        }
        hausbuch.gibHinweise(datenbank != null
                ? new de.freimarken.daten.MariaHaushinweise(datenbank)
                : new de.freimarken.kern.SpeicherHaushinweise());
        // Ein gescheiterter Hinweis klagt hier [B13] - vorher ging er still verloren.
        hausbuch.gibWarnung(getLogger()::warning);
        getServer().getPluginManager().registerEvents(new Haushinweiswache(befehle), this);
    }

    /**
     * DIE STADTHINWEISE [13.12.2026, N48, Nutzerentscheid]: Verliert eine Freistadt ihr letztes
     * vergebenes Grundstueck, legt das Freistadtbuch einen Hinweis in stadt_hinweise. Der
     * Besitzer liest ihn sofort, wenn er online ist, sonst beim naechsten Beitritt - beides
     * ueber EINEN Sendeweg (FreistadtBefehle.liefereStadthinweise; lesen, senden, DANACH
     * vermerken). Ohne Datenbank im Speicher (nach einem Neustart weg).
     */
    private void richteStadthinweiseEin() {
        Freistadtbuch buch = freistadtbuch;
        if (buch == null) {
            return;
        }
        buch.gibStadthinweise(datenbank != null
                        ? new de.freimarken.daten.MariaStadthinweise(datenbank)
                        : new de.freimarken.kern.SpeicherStadthinweise(),
                uhr::instant, wer -> {
                    Player da = getServer().getPlayer(wer);
                    FreistadtBefehle befehle = freistadtBefehle;
                    if (da != null && befehle != null) {
                        befehle.liefereStadthinweise(da);
                    }
                }, getLogger()::info, getLogger()::warning);
        getServer().getPluginManager().registerEvent(
                org.bukkit.event.player.PlayerJoinEvent.class, new org.bukkit.event.Listener() {
                }, org.bukkit.event.EventPriority.MONITOR, (zuhoerer, ereignis) -> {
                    FreistadtBefehle befehle = freistadtBefehle;
                    if (ereignis instanceof org.bukkit.event.player.PlayerJoinEvent da
                            && befehle != null) {
                        befehle.liefereStadthinweise(da.getPlayer());
                    }
                }, this);
    }

    /**
     * DER INNENAUSBAU [09.12.2026, B9]: Journal, Ausbauwache und der Rueckbau im EIGENEN Takt
     * (nie gibMitlaeufer - dessen einen Platz haelt hausTakt). NUR mit Datenbank: Ohne sie
     * ginge das Journal beim Neustart verloren, und der erste Abbau liess nichts fallen.
     * Der Rueckbau laeuft auch bei {@code hausmiete.innenausbau: false} weiter.
     */
    private void richteAusbauEin() {
        Hausschutz schutz = hausschutz;
        HausBefehle befehle = hausBefehle;
        if (hausbuch == null || schutz == null || befehle == null || abholablage == null) {
            return;
        }
        if (datenbank == null) {
            getLogger().warning("Speicherbetrieb: kein INNENAUSBAU in den Miethaeusern - das"
                    + " Rueckbau-Journal braeuchte die Datenbank.");
            return;
        }
        String hauswelt = getConfig().getString(Hausliste.PFAD_WELT, "");
        org.bukkit.World welt = eigeneWelt(hauswelt);
        if (welt == null) {
            return;
        }
        de.freimarken.kern.Rueckbauablage ablage =
                new de.freimarken.daten.MariaRueckbau(datenbank);
        de.freimarken.kern.Rueckbaujournal journal;
        try {
            journal = de.freimarken.kern.Rueckbaujournal.aus(ablage.alle());
        } catch (RuntimeException fehler) {
            getLogger().severe("Innenausbau: Rueckbau-Journal nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ") - Bauen im Haus bleibt aus,"
                    + " die Haeuser mit Zeilen sind bis zum naechsten Start nicht zu mieten.");
            hausbuch.gibRueckbau(haus -> true);
            return;
        }
        ausbauSchreiber = java.util.concurrent.Executors.newSingleThreadExecutor(lauf -> {
            Thread faden = new Thread(lauf, "Freimarken-Rueckbau-Journal");
            faden.setDaemon(true);
            return faden;
        });
        java.util.concurrent.Executor schreiber = ausbauSchreiber;
        Rueckbau rueckbau = new Rueckbau(journal, ablage, abholablage, hausbuch::vertrag,
                uhr::instant, schreiber, (mieter, haus) -> {
                    // Hauptfaden: Rueckbau.schlag ruft das aus dem runTaskTimer unten [B13].
                    befehle.rueckbauFertig(mieter, haus, getServer().getPlayer(mieter));
                    getLogger().info("Rueckbau: Haus " + haus + " fertig, Hausrat beim"
                            + " Kaemmerer fuer " + mieter + ".");
                }, getLogger());
        hausbuch.gibRueckbau(rueckbau::imRueckbau);
        schutz.gibAusbau(journal, null);
        if (verdienstwache != null) {
            verdienstwache.gibHausfrage(schutz::imHaus);
        }
        if (setzwache != null) {
            setzwache.gibHausfrage(schutz::imHaus);
        }
        getServer().getPluginManager().registerEvents(new Ausbauwache(hausbuch,
                weltschluessel(hauswelt), journal, ablage, schreiber, uhr::instant, sprache,
                getLogger(), schutz), this);
        Rueckbau.Welt imSpiel = new Rueckbau.ImSpiel(welt);
        ausbauTakt = getServer().getScheduler().runTaskTimer(this,
                () -> rueckbau.schlag(imSpiel, hauswerte.rueckbauJeTick()), 100L, 20L);
        getLogger().info("Innenausbau: " + journal.haeuser().size() + " Haeuser mit"
                + " Journalzeilen; Bauen im Haus " + (hauswerte.innenausbau() ? "an" : "aus")
                + ".");
    }

    /**
     * DAS HAUSWAPPEN [09.12.2026, B17]: das Wappen des Mieters als Wandbanner am Platz
     * {@code hausmiete.haeuser.<haus>.wappen}. Das Bild kommt aus Wappenbanner.gegenstand
     * (dieselben Muster wie das Banner der Wappenrolle); Wappenbuch und Muster liest es erst
     * beim Zeigen. richteBahnAEin laeuft in onEnable vor richteBahnBEin; fehlte das
     * Wappenbuch doch, bliebe der Platz leer.
     */
    private Hauswappen<org.bukkit.inventory.ItemStack> hauswappen(org.bukkit.World welt,
            java.util.function.Function<String, de.freimarken.kern.Hausvertrag> vertragVon) {
        java.util.concurrent.atomic.AtomicReference<Wappenbanner<org.bukkit.block.banner
                .PatternType>> muster = new java.util.concurrent.atomic.AtomicReference<>();
        return new Hauswappen<>(vertragVon, wer -> {
            de.freimarken.kern.Wappenbuch rolle = wappenbuch;
            return rolle == null ? java.util.Optional.empty()
                    : rolle.eingetragen(wer).map(de.freimarken.kern.Wappenablage.Eintrag::wappen);
        }, (wappen, traeger) -> Wappenbanner.gegenstand(
                muster.updateAndGet(m -> m != null ? m : Wappenbanner.ausRegistry()), wappen,
                traeger, java.util.List.of()), Hauswappen.imSpiel(welt), getLogger());
    }

    /**
     * DIE HEIRAT [11.12.2026, B39, Plan Anhang B]: heirat: lesen, Ablage (MariaDB oder
     * Speicher), Ehebuch auf Kasse und Zug mit der Steuersperre, /heirat, das Menue des
     * Pfarrers (Figur mit menue: trauung) und der Hinweis beim Beitritt. Der gemeinsame
     * Heimatpunkt reist ueber die Heimatreise (reisekosten.heim, dieselben Riegel).
     */
    private void richteHeiratEin() {
        Heiratliste.Ergebnis liste = Heiratliste.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        ehewerte = liste.werte();
        de.freimarken.kern.Eheablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaEhe(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherEhe();
            getLogger().warning("Speicherbetrieb: Die EHEN liegen nur im Speicher - nach einem"
                    + " Neustart ist jeder wieder ledig, der gemeinsame Heimatpunkt ist weg.");
        }
        de.freimarken.kern.Ehebuch ehebuch = new de.freimarken.kern.Ehebuch(ablage,
                () -> ehewerte, kasse, zug);
        ehebuch.gibSteuersperre(steuerweiche);
        java.util.function.Supplier<java.time.ZoneId> zone =
                () -> wirtschaft.werte().zeit().zone();
        heiratBefehle = new HeiratBefehle(ehebuch, sprache, uhr::instant, zone,
                Spielername::von, getServer()::getPlayerExact, getServer()::getPlayer,
                getLogger());
        // Block 2: die Heimatreise liest erst beim Aufruf (sie entsteht womoeglich spaeter).
        heiratBefehle.gibHeimreise((spieler, punkt, aufschrift) -> {
            HeimatBefehle heimat = heimatBefehle;
            if (heimat != null) {
                heimat.fahreGemeinsam(spieler, punkt, aufschrift);
            }
        });
        getServer().getPluginManager().registerEvents(heiratBefehle, this);
        // Trauung nur beim Pfarrer [41f, Nutzer 12.12.2026]: Orte LIVE aus den Figuren mit
        // menue: trauung, die Reichweite LIVE aus heirat.pfarrer-bloecke (0 = ueberall). Ohne
        // Pfarrer-Figur ueberall - sonst koennte niemand mehr heiraten.
        heiratBefehle.gibTrauort(wer -> {
            int radius = ehewerte.pfarrerBloecke();
            Player p = getServer().getPlayer(wer);
            if (radius == 0 || p == null) {
                return radius == 0;
            }
            List<Meisterbuchpult.Kaufort> k = new ArrayList<>();
            if (ortsfiguren != null) {
                ortsfiguren.figuren().stream()
                        .filter(f -> "trauung".equals(f.menue()))
                        .forEach(f -> k.add(new Meisterbuchpult.Kaufort(f.welt(), f.x(),
                                f.y(), f.z())));
            }
            org.bukkit.Location wo = p.getLocation();
            return Meisterbuchpult.inReichweite(k, weltnameZu(p.getWorld()), wo.getX(),
                    wo.getY(), wo.getZ(), radius);
        });
        heiratBefehle.gibAlle(getServer()::getOnlinePlayers);
        getLogger().info("Heirat: Trauung bestaetigen nur im Umkreis von "
                + ehewerte.pfarrerBloecke() + " Bloecken um den Pfarrer (Figur menue: trauung);"
                + " ohne Pfarrer-Figur oder bei 0 ueberall.");
        if (ortsmenues != null) {
            ortsmenues.melde("trauung", new Trauungmenue(ehebuch, sprache, uhr::instant, zone,
                    Spielername::von).alsOrtsseite(), HeiratBefehle.RECHT);
        } else {
            getLogger().warning("Heirat: keine Ortsmenues - der Pfarrer traut nicht, es"
                    + " bleibt /heirat trauung.");
        }
    }

    // BAHN-B-METHODEN: neue Methoden direkt UEBER dieser Zeile

    // --- Bahn C [08.12.2026, R0] ----------------------------------------------------------

    /**
     * Die Fertigkeiten [11.12.2026, C39]: {@code fertigkeiten:} lesen, das Buch auf seine
     * Ablage, die Wache an die Zaehlstelle des Lohns (Verdienstwache). Ohne Datenbank im
     * Speicher. Ohne Verdienstwache gibt es keine Zaehlstelle - dann ruhen sie.
     */
    private void richteFertigkeitenEin() {
        // [J42] Die Ablage VOR dem Lesen: uebernimmFertigkeiten schreibt die Kurve hinein.
        de.freimarken.kern.Fertigkeitsablage ablage = datenbank == null
                ? new de.freimarken.kern.SpeicherFertigkeiten()
                : new de.freimarken.daten.MariaFertigkeiten(datenbank);
        fertigkeitsablage = ablage;
        uebernimmFertigkeiten(getConfig(), true);
        if (verdienstwache == null) {
            getLogger().warning("Fertigkeiten: ohne Verdienst keine Erfahrung - sie ruhen.");
            return;
        }
        de.freimarken.kern.Fertigkeitsbuch buch = new de.freimarken.kern.Fertigkeitsbuch(
                ablage, () -> fertigkeitswerte, () -> uhr.millis());
        java.util.Random wuerfel = new java.util.Random();
        fertigkeitswache = new Fertigkeitswache(buch, () -> fertigkeitswerte,
                () -> wirtschaft.werte().verdienst().loehne(),
                beruf -> berufe.grundberufVon(beruf).orElse(beruf), wuerfel::nextInt,
                () -> getServer().getCurrentTick(),
                p -> p.getInventory().getItemInMainHand().containsEnchantment(
                        org.bukkit.enchantments.Enchantment.SILK_TOUCH),
                getServer()::getPlayer, sprache, getLogger());
        getServer().getPluginManager().registerEvents(fertigkeitswache, this);
        verdienstwache.setzeFertigkeiten(fertigkeitswache);
        if (berufsbefehle != null) {
            berufsbefehle.setzeFertigkeitswache(fertigkeitswache);
        }
        Fertigkeitswache wache = fertigkeitswache;
        fertigkeitenLauf = getServer().getScheduler().runTaskTimer(this, wache::schreibe,
                Fertigkeitswache.TAKT_TICKS, Fertigkeitswache.TAKT_TICKS);
    }

    /** Liest {@code fertigkeiten:} [C39]; beim Neuladen die Zeilen fuer die Antwort. */
    private List<String> uebernimmFertigkeiten(
            org.bukkit.configuration.ConfigurationSection datei, boolean start) {
        Fertigkeitsliste.Ergebnis liste = Fertigkeitsliste.ausKonfiguration(datei, berufe);
        liste.klagen().forEach(getLogger()::severe);
        List<String> antwort = new java.util.ArrayList<>();
        if (start) {
            liste.bericht().forEach(getLogger()::info);
        } else {
            antwort.addAll(Fertigkeitsliste.neuladezeilen(fertigkeitswerte, liste.werte()));
            antwort.addAll(liste.klagen());
        }
        fertigkeitswerte = liste.werte();
        schreibeFertigkeitskurve(liste.werte());
        return antwort;
    }

    /**
     * Die Kurve fuer die Spielerseite [12.12.2026, J42] - EINE Stelle, beim Start und beim
     * Neuladen. Ein Fehler kostet nur die Stufe auf der Seite (sie zeigt dann die Erfahrung),
     * nie den Start oder das Neuladen.
     */
    private void schreibeFertigkeitskurve(de.freimarken.kern.Fertigkeitswerte werte) {
        de.freimarken.kern.Fertigkeitsablage ablage = fertigkeitsablage;
        if (ablage == null) {
            return;
        }
        try {
            ablage.schreibeKurve(werte.kurve());
        } catch (RuntimeException fehler) {
            getLogger().severe("Fertigkeiten: Kurve nicht geschrieben ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - die Spielerseite zeigt nur die Erfahrung.");
        }
    }

    /**
     * Die Hof-Stall-Frage [O44n] fuer den Ruf: Welt aus {@code hausmiete.welt}, dann DIE
     * Regel {@link de.freimarken.kern.Hofstall#amStall} mit {@code stall.hof-abstand}.
     */
    private boolean amEigenenStall(org.bukkit.entity.Player spieler) {
        de.freimarken.kern.Hausbuch buch = hausbuch;
        String hauswelt = getConfig().getString(Hausliste.PFAD_WELT, "");
        if (buch == null || hauswelt.isBlank() || spieler.getWorld() == null
                || !spieler.getWorld().getKey().asString().equals(weltschluessel(hauswelt))) {
            return false;
        }
        org.bukkit.Location ort = spieler.getLocation();
        return de.freimarken.kern.Hofstall.amStall(spieler.getUniqueId(),
                hausverzeichnis.alle(), buch::vertragImSpeicher, ort.getBlockX(),
                ort.getBlockY(), ort.getBlockZ(), rufwerte.hofAbstand()).isPresent();
    }

    /** Baut Bahn C beim Start - einmal, nach richteSteuerEin. Leer bis zur ersten Runde. */
    private void richteBahnCEin() {
        richtePlatzfeuerwerkEin();
        richteFertigkeitenEin();
        // DER STALL [08.12.2026, Teil 7 D5, C3]: das eigene Pferd, nur der Stand in der
        // Datenbank. Die Steuerschuld sperrt jede Tat (Bundkauf). Ohne Datenbank liegt der
        // Stand im Speicher und ist nach einem Neustart weg.
        de.freimarken.kern.Pferdeablage pferdeablage = datenbank == null
                ? new de.freimarken.kern.SpeicherPferde()
                : new de.freimarken.daten.MariaPferde(datenbank);
        uebernimmStall(getConfig(), true);
        stallbuch = new de.freimarken.kern.Stallbuch(pferdeablage, () -> pferdewerte, kasse,
                zug);
        stallbuch.gibSteuersperre(steuerweiche);
        // DER BEGLEITER [09.12.2026, C7]: alle Riegel, bevor je ein Pferd gerufen wird.
        begleiterwache = new Begleiterwache(uhr::instant,
                () -> rufAbklingzeitSekunden, getLogger());
        getServer().getPluginManager().registerEvents(begleiterwache, this);
        // DAS RUFEN [C8]: Pruefungen, Erscheinen, Aufsitzen, erst dann die Buchung - alles in
        // Begleiterwache.rufe. Das Rennen nur gefragt (Rennleitung.faehrt).
        de.freimarken.kern.Stallbuch stall = stallbuch;
        begleiterwache.gibRuf(new Begleiterwache.Rufanschluss(stall::stand,
                () -> pferdewerte, () -> rufwerte, this::weltschluessel, wer -> {
                    Rennleitung leitung = rennleitung;
                    return leitung != null && leitung.faehrt(wer);
                }, kasse, zug, Begleiterwache::erscheineNeben));
        // DER KAMPFMERKER [C17]: Schaden von/an Spieler oder Monster sperrt das Rufen.
        // [E40] Als Feld: der Drachenflug fragt denselben Merker mit eigener Frist.
        kampfmerker = new Kampfmerker(uhr::instant,
                () -> rufwerte.kampfSekunden());
        getServer().getPluginManager().registerEvents(kampfmerker, this);
        begleiterwache.gibKampf(kampfmerker);
        // DER HOF-STALL [13.12.2026, O44n]: am Stallplatz des eigenen Hofs ohne Abklingzeit.
        // Je Ruf gelesen (Hausbuch und Verzeichnis entstehen womoeglich spaeter); nur die
        // Haeuser mit stall, nur der Vertrag aus dem Speicher, nur in hausmiete.welt.
        begleiterwache.gibHofstall(this::amEigenenStall);
        // DAS STALLPFERD REIST MIT [18.12.2026, R53]: Die Reise (richteReisenEin, vorher) fragt
        // die Wache, ob er auf seinem eigenen Pferd sitzt; im Sprung stallt die Wache es ein
        // und laesst es am Ziel ohne Preis neu erscheinen - nur in die Ruf-Welten. Ohne Reise
        // (keine Ankunftswelt) gibt es nichts zu verdrahten.
        if (reise != null) {
            reise.gibStallpferd(begleiterwache);
        }
        pferdBefehle = new PferdBefehle(begleiterwache, () -> rufwerte, sprache);
        // DAS RENNEN MIT EIGENEM PFERD [C10]: der Stand je Start (Bonus, Fell, Abzeichen,
        // Stufe an der Zeit), und der Begleiter geht beim Rennstart heim.
        if (rennleitung != null) {
            Begleiterwache wache = begleiterwache;
            rennleitung.gibStall(stall::stand,
                    wer -> wache.heim(wer, Begleiterwache.Grund.RENNEN));
        }
        // DIE PFERDEKOSMETIK [C14]: Decke und Namensfarbe aus dem Kosmetikstand - der entsteht
        // spaeter in onEnable, darum je Frage gelesen. Begleiter und Rennpferd, EINE Quelle.
        java.util.function.Function<java.util.UUID, Pferdekosmetik.Stand> pferdeschmuck =
                wer -> {
                    Kosmetikstand stand = kosmetikstand;
                    return stand == null ? Pferdekosmetik.Stand.KEINE
                            : stand.pferdeschmuck(wer);
                };
        begleiterwache.gibPferdeschmuck(pferdeschmuck);
        // DER DECKEN-HINWEIS [C16]: die eine Lederfrage aus dem Stallstand, nur bei einer Decke.
        ParzellenBefehle deckenbefehle = befehle;
        if (deckenbefehle != null) {
            deckenbefehle.gibLederfrage(wer -> Pferdekosmetik.traegtLeder(stall.stand(wer)));
        }
        // DAS HAUSTIER [C15]: Erscheinen nur ueber die Begleiterwache (dieselbe Marke, alle
        // Riegel); welches Tier angelegt ist, sagt der Kosmetikstand. Der Takt folgt.
        Begleiterwache tierwache = begleiterwache;
        tierwache.gibHaustier(new Begleiterwache.Tieranschluss(wer -> {
            Kosmetikstand stand = kosmetikstand;
            return stand == null ? java.util.Optional.empty() : stand.haustier(wer);
        }, getServer()::getPlayer, Haustier::erscheineNeben,
                was -> getServer().getScheduler().runTask(this, was),
                () -> rufwerte.haustierAbstand()));
        getServer().getScheduler().runTaskTimer(this, tierwache::tierTakt, 20L, 20L);
        if (rennleitung != null) {
            rennleitung.gibPferdeschmuck(pferdeschmuck);
        }
        // DER TOD [C9]: Stand -> verletzt (Vergleich), dann ein Satz an den Besitzer.
        PferdBefehle pferdSaetze = pferdBefehle;
        pferdSaetze.gibStand(stall::stand);
        begleiterwache.gibVerletzung(wer -> {
            if (stall.verletze(wer, uhr.instant())) {
                Player anwesend = getServer().getPlayer(wer);
                if (anwesend != null) {
                    pferdSaetze.verletzt().forEach(anwesend::sendMessage);
                }
            }
        });
        // DAS MENUE DES STALLMEISTERS [C5]: NUR hier gemeldet. Ortsmenues entsteht einmal
        // in richteFigurenEin (vorher); das Neuladen baut es nicht neu, ein zweites melde
        // wuerfe "schon gemeldet". Die Seite liest Werte und Stand je Klick.
        // Der Name [C6] fragt ueber ein EIGENES Eingabefenster (zustandslos, kein Listener).
        if (ortsmenues != null) {
            Spaeter stallSpaeter = (ticks, was) ->
                    getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
            Ortsmenues menues = ortsmenues;
            Stallmenue stallmenue = new Stallmenue(stallbuch, () -> pferdewerte,
                    sprache::betrag, e -> sprache.wort(Stallmenue.wortsatz(e), Einsatz.keine()),
                    uhr::instant);
            // [C11, last-4] Beim Gehen faellt der eingetippte Name.
            getServer().getPluginManager().registerEvent(
                    org.bukkit.event.player.PlayerQuitEvent.class, new org.bukkit.event.Listener() {
                    }, org.bukkit.event.EventPriority.MONITOR, (zuhoerer, ereignis) -> {
                        if (ereignis instanceof org.bukkit.event.player.PlayerQuitEvent weg) {
                            stallmenue.vergiss(weg.getPlayer().getUniqueId());
                        }
                    }, this);
            ortsmenues.melde("gestuet", stallmenue.alsOrtsseite(this::eigeneWelt, sprache,
                            new Dialogeingabe(sprache, stallSpaeter, getLogger()).mitSperre(this::adresssperre), stallSpaeter,
                            menues::oeffneSeite, pferdSaetze::rufe),
                    STALL_RECHT);
        }
        // DIE MITGLIEDSRECHTE [08.12.2026, Teil 8 M1]: das Plugin fuehrt sie selbst. KEIN
        // Zwischenspeicher: Der Beleg ist der Riegel gegen ein doppeltes Setzen und
        // gehoert an die Datenbank.
        if (datenbank == null) {
            mitgliedsablage = new de.freimarken.kern.SpeicherMitglieder();
            getLogger().warning("Speicherbetrieb: Die MITGLIEDSRECHTE und ihre Belege"
                    + " liegen nur im Speicher - der Manager sieht keinen Beleg und haelt"
                    + " an, und nach einem Neustart ist jedes Recht weg.");
        } else {
            mitgliedsablage = new de.freimarken.daten.MariaMitglieder(datenbank);
        }
        // DIE MITGLIEDSEINSTELLUNGEN [C12]: Abzeichen an/aus und Tafel an/aus (Schema 98).
        // Ohne Datenbank im Speicher - nach einem Neustart gilt wieder ab Werk.
        mitgliedseinstellungen = datenbank == null
                ? new de.freimarken.kern.SpeicherMitgliedseinstellungen()
                : new de.freimarken.daten.MariaMitgliedseinstellungen(datenbank);
        uebernimmMitgliedschaft(getConfig(), true);
        // DIE DRITTE QUELLE DER RECHTE [Teil 8 M2]. Die Rangwache bekommt den Stand gleich
        // nach ihrem Bau (rangwache.mitgliedschaft); der Takt bleibt der einzige
        // Zeitgeber. Gelesen wird SOFORT im Hauptfaden, wie der Rang: Kaeme der Knoten
        // erst nebenher, holte die Ankunftswache ein Mitglied beim Beitritt aus der
        // Vogtei, bevor seine Rechte da sind.
        mitgliederstand = new Mitgliederstand(mitgliedsablage, uhr::instant,
                Mitgliederstand.SOFORT, wer -> {
                    Ankunftswache wache = ankunftswache;
                    if (wache != null) {
                        wache.holeHeim(wer);
                    }
                }, () -> mitgliedsstufen, () -> mitgliedErinnerungTage, sprache,
                getLogger());
        // DAS NEUZEICHNEN BEIM STUFENWECHSEL [C12]: nach mitglied setze und nach dem Ablauf
        // im Takt - derselbe Weg wie nach Kauf/Anlegen (Kosmetikstand.erneuere). Das Feld
        // wird beim Aufruf gelesen: onDisable nullt es.
        // DER ERINNERUNGS-STEMPEL [C12]: einmal je Fenster statt je Sitzung.
        mitgliederstand.gibStempel(mitgliedseinstellungen);
        mitgliederstand.gibNeuzeichner(wer -> {
            Kosmetikstand stand = kosmetikstand;
            if (stand != null) {
                stand.erneuere(wer);
            }
        });
        // /mitglied [C12]: Stand, Abzeichen und Tafel - nach dem Abzeichen-Schalter derselbe
        // Neuzeichenweg.
        Mitgliederstand mitstand = mitgliederstand;
        mitgliedBefehle = new MitgliedBefehle(this::mitgliedsstufeVon, mitstand::endeAlsDatum,
                () -> mitgliedseinstellungen, wer -> {
                    Kosmetikstand stand = kosmetikstand;
                    if (stand != null) {
                        stand.erneuere(wer);
                    }
                }, sprache, getLogger());
        mitgliedBefehle.gibTafel(stiftertafel);
        mitgliedszweig = new Mitgliedskonsole(mitgliedsablage, this::premiumWelten,
                () -> mitgliedsstufen, uhr::instant, getLogger())
                .nachNeu(kennung -> {
                    Player anwesend = getServer().getPlayer(kennung);
                    if (anwesend != null && rangwache != null) {
                        rangwache.mitgliedGeaendert(anwesend);
                    }
                });
        // NUR MIT STUFE [C11]: das Kosmetikhaus entsteht vorher (onEnable); ohne diese
        // Zeile legt niemand einen nur-mitglied-Posten an (geschlossen).
        if (kosmetikhausFuerAusbau != null) {
            kosmetikhausFuerAusbau.gibMitgliedschaft(wer -> mitgliedsstufeVon(wer).isPresent());
        }
    }

    /**
     * Uebernimmt die neu gelesene Datei fuer Bahn C - im Neuladen nach der Wirtschaft.
     *
     * @return die Zeilen fuer die Neulade-Antwort [C10, F9]: je geaenderter Stallwert eine,
     *         dazu die Klagen und der Bericht der Stallliste
     */
    private List<String> uebernimmBahnC(org.bukkit.configuration.ConfigurationSection datei) {
        List<String> antwort = new java.util.ArrayList<>(uebernimmMitgliedschaft(datei, false));
        antwort.addAll(uebernimmStall(datei, false));
        antwort.addAll(uebernimmPlatzfeuerwerk(datei, false));
        antwort.addAll(uebernimmFertigkeiten(datei, false));
        return antwort;
    }

    /** Beendet die Laeufe der Bahn C - im Abschalten, vor allem anderen Abbau. */
    private void beendeBahnC() {
        // Die Fertigkeiten [C39]: Takt aus, offenen Zuwachs schreiben - vor datenbank.close.
        if (fertigkeitenLauf != null) {
            fertigkeitenLauf.cancel();
            fertigkeitenLauf = null;
        }
        if (fertigkeitswache != null) {
            fertigkeitswache.schreibe();
        }
        // Das Platzfeuerwerk [C25]: der Lauf endet, jeder Klang am Festplatz verstummt.
        if (platzfeuerwerkLauf != null) {
            platzfeuerwerkLauf.cancel();
            platzfeuerwerkLauf = null;
        }
        if (platzfeuerwerk != null) {
            platzfeuerwerk.beende();
            platzfeuerwerk = null;
        }
        // Riegel 17 [C7]: Kein Begleiter bleibt ueber das Ende des Plugins in der Welt.
        if (begleiterwache != null) {
            begleiterwache.alleHeim(Begleiterwache.Grund.PLUGINENDE);
            begleiterwache = null;
        }
    }

    /**
     * Liest {@code mitgliedschaft:} [08.12.2026, Teil 8 M1] - beim Start und bei jedem
     * Neuladen; die Klagen ins Protokoll, die Stufennamen ins Feld. Die Leihe wird gegen die
     * GELTENDE Kosmetik geprueft [C11] - im Neuladen ist die Wirtschaft schon neu.
     *
     * @return beim Neuladen die Zeilen fuer die Antwort [C11], beim Start keine
     */
    private List<String> uebernimmMitgliedschaft(
            org.bukkit.configuration.ConfigurationSection datei, boolean start) {
        Mitgliedschaftsliste.Ergebnis liste = Mitgliedschaftsliste.ausKonfiguration(datei,
                wirtschaft.werte().muenzhaus().kosmetik());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        List<String> antwort = new java.util.ArrayList<>();
        if (!start) {
            Mitgliedschaftsliste.neuladezeilen(mitgliedswerte, mitgliedErinnerungTage,
                    liste.werte(), liste.erinnerungTage()).forEach(getLogger()::info);
            antwort.addAll(Mitgliedschaftsliste.antwort(mitgliedswerte, mitgliedErinnerungTage,
                    liste));
        }
        mitgliedswerte = liste.werte();
        mitgliedsstufen = liste.werte().namen();
        mitgliedErinnerungTage = liste.erinnerungTage();
        return antwort;
    }

    /**
     * Die GELTENDE Mitgliedsstufe dieses Spielers mit ihrer Leihe [09.12.2026, C11] - aus
     * dem Speicher des Mitgliederstands (nur gueltige Knoten), leer ohne Stufe oder vor dem
     * Bau. Fuer Kosmetikstand (Leihe) und Kosmetikhaus (nur-mitglied).
     */
    private java.util.Optional<de.freimarken.kern.Mitgliedswerte.Stufe> mitgliedsstufeVon(
            java.util.UUID wer) {
        Mitgliederstand stand = mitgliederstand;
        if (stand == null || wer == null) {
            return java.util.Optional.empty();
        }
        return Mitgliedsfrage.stufeAus(stand.knoten(wer), mitgliedswerte);
    }

    /** Die Namen der Welten mit {@code premium: true} - je Befehl gefragt. */
    private java.util.Set<String> premiumWelten() {
        java.util.Set<String> namen = new java.util.TreeSet<>();
        angaben.values().forEach(angabe -> {
            if (angabe.premium()) {
                namen.add(angabe.name());
            }
        });
        return namen;
    }

    /** Das Recht des Stallmeisters [C5] - Menue gestuet. */
    static final String STALL_RECHT = "freimarken.pferd";

    /**
     * Liest {@code stall:} [09.12.2026, C5] - beim Start (vor dem Stallbuch) und bei jedem
     * Neuladen. Klagen und Startberichtzeile ins Protokoll; beim Neuladen je geaenderter
     * Wert eine Zeile.
     */
    private List<String> uebernimmStall(org.bukkit.configuration.ConfigurationSection datei,
                                        boolean start) {
        Stallliste.Ergebnis liste = Stallliste.ausKonfiguration(datei);
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        List<String> antwort = new java.util.ArrayList<>();
        if (!start) {
            // Die Neulade-Antwort [C10, F9-Auftrag]: geaenderte Werte, Klagen, fehlende
            // Blaetter (Stallliste.antwort ueber Stallliste.neuladezeilen).
            Stallliste.neuladezeilen(pferdewerte, liste.werte(), rufwerte, liste.ruf())
                    .forEach(getLogger()::info);
            antwort.addAll(Stallliste.antwort(pferdewerte, rufwerte, liste));
        }
        pferdewerte = liste.werte();
        // Das Rufen [C8]: Preis und Welten je Ruf gelesen, die Abklingzeit ueber ihr Feld.
        rufwerte = liste.ruf();
        rufAbklingzeitSekunden = liste.ruf().abklingzeitSekunden();
        return antwort;
    }
    /**
     * Wie oft die Sammelmeldung der Shopbesitzer kommt [13.12.2026, K44 Nacharbeit] - in
     * Minuten, 0 = nur beim Einloggen. Bei jedem Takt gelesen, darum wirkt ein Neuladen ohne
     * PFAD-Zeile.
     */
    int shopmeldungTaktMinuten() {
        int minuten = getConfig().getInt("shopmeldung.takt-minuten", 10);
        return Math.max(0, Math.min(1440, minuten));
    }

    /**
     * Wie lange die Bauzaehlung je Spieler gemerkt wird [K44 Behebung] - aus
     * {@code blockbuch.bauzaehlung-minuten}, 0 bis 1440, ab Werk 10. Gelesen bei jedem
     * Aufruf, ein Neuladen wirkt sofort; ein Wert ausserhalb wird an die Grenze gelegt.
     */
    long bauzaehlungMinuten() {
        int minuten = getConfig().getInt("blockbuch.bauzaehlung-minuten", 10);
        return Math.max(0, Math.min(1440, minuten));
    }

    /**
     * Ob ein Titel-Posten ein Teamrollen-Wort traegt [K44, Nutzer 12.12.2026] - der
     * Postenname ODER das Titelwort aus der Sprachdatei, gegen {@code titelsperre.woerter}
     * (fehlt die Liste ganz, gilt {@link de.freimarken.kern.Titelsperre#VORGABE}; eine
     * LEERE Liste sperrt nichts). Gelesen bei jedem Aufruf - ein Neuladen wirkt sofort.
     */
    boolean titelGesperrt(String schluessel) {
        if (schluessel == null || schluessel.isBlank()) {
            return false;
        }
        List<String> woerter = getConfig().isList("titelsperre.woerter")
                ? getConfig().getStringList("titelsperre.woerter")
                : de.freimarken.kern.Titelsperre.VORGABE;
        String wort = null;
        Sprache jetzt = sprache;
        if (jetzt != null) {
            try {
                wort = jetzt.wort(new Muenzname(schluessel), Einsatz.keine());
            } catch (RuntimeException fehler) {
                // Ohne Wort bleibt der Postenname - geprueft wird trotzdem.
                wort = null;
            }
        }
        return de.freimarken.kern.Titelsperre.trifft(woerter, schluessel, wort).isPresent();
    }

    /**
     * Ob dieser Spieler sein Abzeichen zeigt [09.12.2026, C12] - aus der Einstellung, ab Werk
     * ja. Stoert die Ablage, gilt ab Werk (ein Abzeichen zu viel ist harmloser als eines,
     * das stumm fehlt), und es steht im Protokoll.
     */
    private boolean abzeichenAn(java.util.UUID wer) {
        de.freimarken.kern.Mitgliedseinstellungsablage ablage = mitgliedseinstellungen;
        if (ablage == null || wer == null) {
            return true;
        }
        try {
            return ablage.lies(wer).map(de.freimarken.kern.Mitgliedseinstellung::abzeichen)
                    .orElse(true);
        } catch (RuntimeException gestoert) {
            getLogger().warning("Mitgliedseinstellung von " + wer + " nicht lesbar ("
                    + gestoert.getClass().getSimpleName() + ": " + gestoert.getMessage()
                    + ") - das Abzeichen gilt ab Werk (an).");
            return true;
        }
    }

    /**
     * Die Mitgliedsstufen der Anwesenden nach einem Plugin-Neustart [09.12.2026, C13,
     * Gutachten 4 Befund 1] - gerufen in onEnable gleich VOR zeigeKosmetikAllen. Erst dort:
     * Die Rangwache entsteht NACH richteBahnCEin (am Ende von richteBahnCEin ist sie noch
     * null, die Schleife taete still nichts), und der Kosmetikstand danach. So zeichnet
     * zeigeKosmetikAllen schon MIT der Leihe, und die Rechte gelten sofort.
     */
    private void ladeMitgliederDerAnwesenden() {
        Rangwache wache = rangwache;
        if (wache != null) {
            wache.anwesendeNeu(getServer().getOnlinePlayers());
        }
    }

    /**
     * DAS PLATZFEUERWERK [10.12.2026, C25]: Wellen und Musik am Festplatz waehrend eines
     * Stadtfests - ein EIGENER Lauf (jede Sekunde ein Schritt), die Feste ueber EINE Naht
     * (festeFuerPlatzfeuerwerk) und nur alle abtasten-sekunden gelesen. Gerufen als ERSTE
     * Zeile von richteBahnCEin; das Festbuch entsteht spaeter und wird je
     * Abtasten frisch gefragt. Die Raketen tragen die Marke der Feuerwerkswache.
     * [C27] Gelesen wird im Nebenfaden (Platzfeuerwerk.nebenfaden): die Feste und die Auswahl
     * des Stadtschmucks; die Kosmetikwerte und alle Bukkit-Aufrufe bleiben im Hauptfaden.
     */
    private void richtePlatzfeuerwerkEin() {
        uebernimmPlatzfeuerwerk(getConfig(), true);
        platzfeuerwerk = new Platzfeuerwerk(this::festeFuerPlatzfeuerwerk,
                new Platzfeuerwerk.Farbquelle(this::stadtauswahlFuerPlatzfeuerwerk,
                        this::kosmetikwerteFuerPlatzfeuerwerk),
                () -> platzfeuerwerkwerte, uhr::instant,
                Platzfeuerwerk.ueberBukkit(getServer(),
                        new NamespacedKey(this, Feuerwerkwache.MARKE)),
                Platzfeuerwerk.nebenfaden(this), getLogger());
        Platzfeuerwerk lauf = platzfeuerwerk;
        platzfeuerwerkLauf = getServer().getScheduler().runTaskTimer(this, lauf::schritt,
                20L, 20L);
    }

    /**
     * DIE NAHT der Feste fuer das Platzfeuerwerk [C25; Merge 25: Festbuch.offene() aus E24]:
     * alle offenen Feste in EINEM Lesen (nur lesen) statt je Freistadt eines; welche gerade
     * laufen, entscheidet der Lauf. {@code null}, solange das Festbuch fehlt.
     */
    private List<de.freimarken.kern.Festablage.Fest> festeFuerPlatzfeuerwerk() {
        de.freimarken.kern.Festbuch buch = festbuch;
        return buch == null ? null : buch.offene();
    }

    /**
     * Liest {@code platzfeuerwerk:} [C25] - beim Start und bei jedem Neuladen. Klagen und
     * Berichtzeile ins Protokoll; beim Neuladen je geaenderter Wert eine Zeile und die
     * Klagen in die Antwort.
     */
    private List<String> uebernimmPlatzfeuerwerk(
            org.bukkit.configuration.ConfigurationSection datei, boolean start) {
        Platzfeuerwerk.Ergebnis liste = Platzfeuerwerk.ausKonfiguration(datei);
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        List<String> antwort = new java.util.ArrayList<>();
        if (!start) {
            List<String> neu = Platzfeuerwerk.neuladezeilen(platzfeuerwerkwerte,
                    liste.werte());
            neu.forEach(getLogger()::info);
            antwort.addAll(neu);
            antwort.addAll(liste.klagen());
        }
        platzfeuerwerkwerte = liste.werte();
        return antwort;
    }

    /**
     * DIE NAHT der Stadtfarben fuer das Platzfeuerwerk [C26, geteilt C27]: EINE Abfrage fuer
     * alle Stadtkassen (die Traeger des Stadtschmucks), je Abtasten gefragt, nie je Welle -
     * IM NEBENFADEN, darum nur die Ablage (lesende Verbindung), keine Werte.
     * {@code null}, solange es keinen Kosmetik-Speicher gibt.
     */
    private Map<java.util.UUID, Map<Kosmetikart, String>> stadtauswahlFuerPlatzfeuerwerk() {
        Kosmetikablage ablage = kosmetikablage;
        if (ablage == null) {
            return null;
        }
        return ablage.auswahlAller(Platzfeuerwerk.STADTARTEN);
    }

    /**
     * Die Kosmetikwerte fuer die Stadtfarben [C27] - NUR im Hauptfaden gefragt (Rueckweg des
     * Abtastens). {@code null}, solange es keine Wirtschaft gibt.
     */
    private de.freimarken.kern.Kosmetikwerte kosmetikwerteFuerPlatzfeuerwerk() {
        Wirtschaftsstand stand = wirtschaft;
        return stand == null ? null : stand.werte().muenzhaus().kosmetik();
    }

    // BAHN-C-METHODEN: neue Methoden direkt UEBER dieser Zeile

    // --- Bahn D [09.12.2026, R11] ---------------------------------------------------------

    /** Baut Bahn D beim Start - einmal, nach richteBahnCEin. */
    private void richteBahnDEin() {
        // DIE GEDENKTAFELN [09.12.2026, D2, D11]: Vorkasse und Antrag in einem Zug; die
        // Steuerschuld sperrt das Stiften. Ohne Datenbank liegen die Antraege im Speicher.
        de.freimarken.kern.Gedenkablage gedenkablage = datenbank == null
                ? new de.freimarken.kern.SpeicherGedenken()
                : new de.freimarken.daten.MariaGedenken(datenbank);
        uebernimmGedenken(getConfig(), true);
        gedenkbuch = new de.freimarken.kern.Gedenkbuch(gedenkablage, () -> gedenkwerte, kasse,
                zug);
        gedenkbuch.gibSteuersperre(steuerweiche);
        // [D14] Ein stehender Eintrag auf einem Platz, den die Bauseite nicht mehr lesbar
        // nennt: Klage beim Start (bleibt bezahlt; das Team entfernt ihn).
        try {
            List<de.freimarken.kern.Gedenkablage.Eintrag> stehend = new ArrayList<>(
                    gedenkbuch.stehende(de.freimarken.kern.Gedenkwerte.TAFEL));
            stehend.addAll(gedenkbuch.stehende(de.freimarken.kern.Gedenkwerte.STATUE));
            Gedenkliste.verwaiste(gedenkwerte, stehend).forEach(getLogger()::severe);
        } catch (RuntimeException fehler) {
            getLogger().warning("Gedenken: stehende Eintraege beim Start nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ") - die Pruefung der Plaetze"
                    + " entfaellt bis zum naechsten Start.");
        }
        // DIE TAFEL AM ORT [D12]: Welt und Orte nur beim Start (Bauseite). Ohne sie bleibt
        // der Stiften-Knopf "kommt bald" (Gedenkseiten.stiftenOffen).
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Gedenkliste.Tafelorte orte = Gedenkliste.tafelorte(getConfig(), klagen, bericht);
        // DIE STATUEN [D15]: Vorlagen nur beim Start (Bauseite gedenken.vorlagen); die Groesse
        // misst der StructureManager AUS DER DATEI. Ohne Welt, Sockel oder Vorlage "kommt bald".
        java.nio.file.Path statuenOrdner = getDataFolder().toPath().resolve("statuen");
        // [D16, Pruefer 15] Die gemessene Structure bleibt gehalten: gesetzt wird GENAU die
        // beim Start gepruefte, kein zweites Laden zur Laufzeit.
        Map<java.nio.file.Path, org.bukkit.structure.Structure> gemessen =
                new java.util.concurrent.ConcurrentHashMap<>();
        java.util.function.Function<java.nio.file.Path, int[]> masse = datei -> {
            org.bukkit.structure.Structure geladen = ladeStatue(datei);
            org.bukkit.util.BlockVector g = geladen.getSize();
            gemessen.put(datei, geladen);
            return new int[] {g.getBlockX(), g.getBlockY(), g.getBlockZ()};
        };
        Map<String, Statuenbau.Vorlage> vorlagen = Gedenkliste.vorlagen(getConfig(),
                statuenOrdner, masse, klagen);
        gedenkwerte = gedenkwerte.mitVorlagen(List.copyOf(vorlagen.keySet()));
        klagen.forEach(getLogger()::severe);
        bericht.forEach(getLogger()::info);
        org.bukkit.World gedenkwelt = eigeneWelt(orte.welt());
        Statuenbau statuenbau = new Statuenbau(vorlagen, orte.sockel(),
                gedenkwelt == null ? null : statuensetzer(gedenkwelt, gemessen), getLogger());
        getLogger().info("Statuen: " + vorlagen.size() + " Vorlagen, " + orte.sockel().size()
                + " Sockel - " + (statuenbau.offen() ? "stiftbar" : "kommt bald") + ".");
        Map<String, de.freimarken.kern.Rennstrecke.Punkt> inschriften =
                new java.util.LinkedHashMap<>();
        orte.sockel().forEach((sockel, ort) -> inschriften.put(sockel, ort.inschrift()));
        gedenktafel = new Gedenktafel(gedenkwelt, gedenkbuch, orte.orte(), inschriften,
                statuenbau::figur, sprache, Spielername::von, getLogger(),
                java.time.ZoneId.systemDefault());
        if (gedenktafel.hatOrte()) {
            getServer().getPluginManager().registerEvents(gedenktafel, this);
            gedenktafel.zeichne();
        }
        if (!gedenktafel.hatTafel()) {
            getLogger().severe("Gedenktafeln: keine Tafel am Ort (Welt \"" + orte.welt()
                    + "\" nicht geladen oder gedenken.tafeln ohne Orte) - das Stiften"
                    + " bleibt \"kommt bald\".");
        }
        // DIE SEITEN [D12]: "Stiften" und "Antraege" im Menue des Spendenverwalters.
        if (ortsmenues != null) {
            Spaeter gedenkSpaeter = (ticks, was) ->
                    getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
            Ortsmenues gedenkmenues = ortsmenues;
            Gedenktafel tafel = gedenktafel;
            Gedenkseiten gedenkseiten = new Gedenkseiten(gedenkbuch, sprache,
                    new Dialogeingabe(sprache, gedenkSpaeter, getLogger()).mitSperre(this::adresssperre), gedenkSpaeter,
                    gedenkmenues::oeffneSeite, tafel::hatTafel, tafel::zeichne,
                    Spielername::von, uhr::instant, getServer()::getPlayer);
            gedenkseiten.gibStatuen(statuenbau);
            // [D23] "Deine Gedenktafel steht" beim Beitritt erst nach dem Zeichnen.
            gedenkseiten.gibTafelfrage(tafel::steht);
            // [D28] "haengt noch" nur auf einem Platz MIT Ort - dieselbe Quelle wie tafelDa.
            gedenkseiten.gibOrtfrage(tafel::hatOrt);
            ortsmenues.gibGedenken(gedenkseiten);
            // [D13] Der Stifterhinweis beim Beitritt (lesen, senden, vermerken); ein Fehler
            // haelt den Beitritt nicht auf. [Pruefer 12] Beim Gehen faellt das Angebot.
            getServer().getPluginManager().registerEvent(
                    org.bukkit.event.player.PlayerJoinEvent.class, new org.bukkit.event.Listener() {
                    }, org.bukkit.event.EventPriority.MONITOR, (zuhoerer, ereignis) -> {
                        if (ereignis instanceof org.bukkit.event.player.PlayerJoinEvent da) {
                            try {
                                gedenkseiten.liefereHinweise(da.getPlayer());
                            } catch (RuntimeException fehler) {
                                getLogger().warning("Gedenken: Beitrittshinweis nicht"
                                        + " zugestellt (" + fehler.getClass().getSimpleName()
                                        + ": " + fehler.getMessage() + ") - er kommt beim"
                                        + " naechsten Beitritt wieder.");
                            }
                        }
                    }, this);
            getServer().getPluginManager().registerEvent(
                    org.bukkit.event.player.PlayerQuitEvent.class, new org.bukkit.event.Listener() {
                    }, org.bukkit.event.EventPriority.MONITOR, (zuhoerer, ereignis) -> {
                        if (ereignis instanceof org.bukkit.event.player.PlayerQuitEvent weg) {
                            gedenkseiten.vergiss(weg.getPlayer().getUniqueId());
                        }
                    }, this);
        }
    }

    /**
     * Uebernimmt die neu gelesene Datei fuer Bahn D - im Neuladen nach Bahn C.
     *
     * @return die Zeilen fuer die Neulade-Antwort
     */
    private List<String> uebernimmBahnD(org.bukkit.configuration.ConfigurationSection datei) {
        return uebernimmGedenken(datei, false);
    }

    /**
     * Liest {@code gedenken:} [D11] - beim Start und bei jedem Neuladen. Die Plaetze
     * (Bauseite {@code gedenken.tafeln}) gelten nur beim Start; das Neuladen behaelt sie.
     *
     * @return die Zeilen fuer die Neulade-Antwort: je geaendertem Wert eine, dazu die Klagen
     */
    private List<String> uebernimmGedenken(org.bukkit.configuration.ConfigurationSection datei,
                                           boolean start) {
        Gedenkliste.Ergebnis liste = Gedenkliste.ausKonfiguration(datei);
        liste.klagen().forEach(getLogger()::severe);
        de.freimarken.kern.Gedenkwerte alt = gedenkwerte;
        de.freimarken.kern.Gedenkwerte neu = start ? liste.werte()
                : liste.werte().mitBauseite(alt);
        List<String> zeilen = new ArrayList<>(start ? List.of()
                : Gedenkliste.neuladezeilen(alt, neu));
        if (start) {
            liste.bericht().forEach(getLogger()::info);
        } else {
            zeilen.addAll(liste.klagen());
        }
        gedenkwerte = neu;
        return zeilen;
    }

    /** Laedt eine Statuen-Datei ueber den StructureManager [D15]; wirft, wenn sie unlesbar ist. */
    private org.bukkit.structure.Structure ladeStatue(java.nio.file.Path datei) {
        try {
            return getServer().getStructureManager().loadStructure(datei.toFile());
        } catch (java.io.IOException fehler) {
            throw new java.io.UncheckedIOException(fehler);
        }
    }

    /**
     * Die Naht der Statuen zur Welt [D15]: setzt die Datei ohne Wesen, Mirror NONE, integrity
     * 1; leert den Quader Block fuer Block auf Luft. [D16] Gesetzt wird die beim Start
     * gemessene Structure ({@code gemessen}); fehlt sie, wirft setze (Statuenbau meldet).
     * Spieler im Kasten kommen vorher auf den Stand ausserhalb (Probeserver: Stand frei?).
     */
    private Statuenbau.Setzer statuensetzer(org.bukkit.World welt,
            Map<java.nio.file.Path, org.bukkit.structure.Structure> gemessen) {
        return new Statuenbau.Setzer() {
            @Override
            public void setze(java.nio.file.Path datei, Statuenbau.Setzung s) {
                org.bukkit.structure.Structure geladen = gemessen.get(datei);
                if (geladen == null) {
                    throw new IllegalStateException("Vorlage beim Start nicht gemessen: "
                            + datei.getFileName());
                }
                geladen.place(new org.bukkit.Location(welt, s.x(), s.y(), s.z()),
                        false, org.bukkit.block.structure.StructureRotation.valueOf(
                                s.drehung()), org.bukkit.block.structure.Mirror.NONE, 0, 1.0F,
                        new java.util.Random());
            }

            @Override
            public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
                for (int x = x0; x <= x1; x++) {
                    for (int y = y0; y <= y1; y++) {
                        for (int z = z0; z <= z1; z++) {
                            welt.getBlockAt(x, y, z).setType(org.bukkit.Material.AIR, false);
                        }
                    }
                }
            }

            @Override
            public void versetze(String platz, int x0, int y0, int z0, int x1, int y1, int z1,
                                 int sx, int sy, int sz) {
                // [D21, Gutachten 12] ERST die Begleiter heim, DANN die Spieler versetzen -
                // die Regel steht in Statuenbau.raeumeKasten; hier nur die Bukkit-Haken.
                Begleiterwache wache = begleiterwache;
                Statuenbau.raeumeKasten(imKasten(x0, y0, z0, x1, y1, z1),
                        new Statuenbau.Kastenhaken<org.bukkit.entity.Entity>() {
                            @Override
                            public boolean istBegleiter(org.bukkit.entity.Entity w) {
                                return Begleiterwache.istBegleiter(w);
                            }

                            @Override
                            public boolean istAktiv(org.bukkit.entity.Entity w) {
                                return wache != null && wache.istAktiv(w);
                            }

                            @Override
                            public boolean istTier(org.bukkit.entity.Entity w) {
                                return Begleiterwache.istTier(w);
                            }

                            @Override
                            public java.util.Optional<java.util.UUID> besitzer(
                                    org.bukkit.entity.Entity w) {
                                return Begleiterwache.besitzerAus(Begleiterwache.markeVon(w));
                            }

                            @Override
                            public void heim(java.util.UUID b, Begleiterwache.Grund grund) {
                                wache.heim(b, grund);
                            }

                            @Override
                            public void heimTier(java.util.UUID b, Begleiterwache.Grund grund) {
                                wache.heimTier(b, grund);
                            }

                            @Override
                            public void entferne(org.bukkit.entity.Entity w) {
                                w.remove();
                            }

                            @Override
                            public void teleportiere(org.bukkit.entity.Entity w) {
                                w.teleport(new org.bukkit.Location(welt, sx + 0.5, sy, sz + 0.5,
                                        w.getLocation().getYaw(), w.getLocation().getPitch()));
                            }

                            @Override
                            public void melde(java.util.UUID b) {
                                Gedenkseiten.meldeBegleiterHeim(sprache, getServer()::getPlayer,
                                        b, platz);
                            }
                        });
            }

            @Override
            public boolean spielerImKasten(int x0, int y0, int z0, int x1, int y1, int z1) {
                // [D19, Pruefer 18] DERSELBE Kasten wie beim Versetzen.
                return !imKasten(x0, y0, z0, x1, y1, z1).isEmpty();
            }

            @Override
            public boolean stehtEtwas(int x0, int y0, int z0, int x1, int y1, int z1) {
                // [D26] Nie laden: ist ein Chunk des Quaders nicht geladen, heisst es nein.
                for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
                    for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                        if (!welt.isChunkLoaded(cx, cz)) {
                            return false;
                        }
                    }
                }
                for (int x = x0; x <= x1; x++) {
                    for (int y = y0; y <= y1; y++) {
                        for (int z = z0; z <= z1; z++) {
                            if (!welt.getBlockAt(x, y, z).getType().isAir()) {
                                return true;
                            }
                        }
                    }
                }
                return false;
            }

            /**
             * Spieler UND Begleiter im Quader (beide Ecken eingeschlossen) - EINE
             * Kastenrechnung [D21]: Spieler nach ihrem Standort, Begleiter, sobald ihr Umriss
             * den Quader schneidet (ein Pferd ragt ueber seinen Standort hinaus).
             */
            private List<org.bukkit.entity.Entity> imKasten(int x0, int y0, int z0, int x1,
                                                            int y1, int z1) {
                org.bukkit.util.BoundingBox kasten = new org.bukkit.util.BoundingBox(x0, y0, z0,
                        x1 + 1, y1 + 1, z1 + 1);
                return Statuenbau.imKasten(welt.getNearbyEntities(kasten),
                        w -> w instanceof org.bukkit.entity.Player
                                && kasten.contains(w.getLocation().toVector()),
                        Begleiterwache::istBegleiter);
            }

            @Override
            public boolean standFrei(int x, int y, int z) {
                // [D17, D18, Pruefer 16/17] Die Welt liefert die Bloecke, Statuenbau
                // entscheidet (passierbar, nicht in GEFAHR, fester Boden).
                org.bukkit.block.Block fuss = welt.getBlockAt(x, y, z);
                org.bukkit.block.Block kopf = welt.getBlockAt(x, y + 1, z);
                org.bukkit.block.Block boden = welt.getBlockAt(x, y - 1, z);
                return Statuenbau.standSicher(fuss.isPassable(), fuss.getType().name(),
                        kopf.isPassable(), kopf.getType().name(), boden.getType().isSolid(),
                        boden.getType().name());
            }

            @Override
            public java.util.OptionalInt ueberHoechstem(int x, int y, int z) {
                // [D18, D19, Pruefer 17/18] Nur auf sicherem Grund (fest, nicht in der
                // Bodenliste) - sonst versetzt niemand.
                org.bukkit.block.Block oben = welt.getHighestBlockAt(x, z);
                return Statuenbau.bodenSicher(oben.getType().isSolid(), oben.getType().name())
                        ? java.util.OptionalInt.of(oben.getY() + 1)
                        : java.util.OptionalInt.empty();
            }
        };
    }

    /** Beendet die Laeufe der Bahn D - im Abschalten, vor allem anderen Abbau. */
    private void beendeBahnD() {
        if (gedenktafel != null) {
            gedenktafel.beende();
        }
    }
    /**
     * Die Werbebremse fuer die Textfenster [D40] - leer, solange die Wache noch nicht steht.
     */
    private List<net.kyori.adventure.text.Component> adresssperre(Player wer, String text) {
        Adresswache wache = adresswache;
        return wache == null ? List.of() : wache.sperrt(wer, text);
    }

    /** Die Adressablage [D40]: MariaDB, sonst Speicher (mit Warnzeile). */
    private synchronized de.freimarken.kern.Adressablage adressablage() {
        if (adressablage == null) {
            if (datenbank != null) {
                adressablage = new de.freimarken.daten.MariaAdressen(datenbank);
            } else {
                adressablage = new de.freimarken.kern.SpeicherAdressen();
                getLogger().warning("Und die ZWEITKONTEN: Adresshashes liegen nur im Speicher"
                        + " - nach einem Neustart beginnt die Erkennung neu.");
            }
        }
        return adressablage;
    }

    /**
     * Das Salz der Adresshashes [D40]: zweitkonten-salz.txt im Pluginordner, beim ersten
     * Gebrauch mit 32 Zufallsbytes angelegt. Geht die Datei verloren, passen alte Hashes
     * nicht mehr - nach der Loeschfrist ist das von selbst vorbei.
     */
    private synchronized byte[] zweitkontenSalz() {
        if (zweitkontenSalz != null) {
            return zweitkontenSalz;
        }
        java.nio.file.Path datei = getDataFolder().toPath().resolve("zweitkonten-salz.txt");
        try {
            if (java.nio.file.Files.isRegularFile(datei)) {
                byte[] gelesen = java.util.HexFormat.of().parseHex(
                        java.nio.file.Files.readString(datei).strip());
                if (gelesen.length >= de.freimarken.kern.Adresshash.KUERZESTES_SALZ) {
                    zweitkontenSalz = gelesen;
                    return zweitkontenSalz;
                }
                getLogger().warning("Zweitkonten: " + datei.getFileName() + " ist zu kurz -"
                        + " ein neues Salz wird angelegt.");
            }
            byte[] neu = new byte[32];
            new java.security.SecureRandom().nextBytes(neu);
            java.nio.file.Files.createDirectories(datei.getParent());
            java.nio.file.Files.writeString(datei, java.util.HexFormat.of().formatHex(neu));
            zweitkontenSalz = neu;
            return zweitkontenSalz;
        } catch (java.io.IOException | IllegalArgumentException fehler) {
            throw new IllegalStateException("Zweitkonten-Salz nicht lesbar/schreibbar: "
                    + fehler.getMessage(), fehler);
        }
    }

    // BAHN-D-METHODEN: neue Methoden direkt UEBER dieser Zeile

    // --- Hilfe und Wiki [10.12.2026, F32] -------------------------------------------------

    /** {@code hilfe:} [F32] - beim Start und bei jedem Neuladen gelesen. */
    private volatile Hilfewerte hilfewerte = Hilfewerte.VORGABE;

    /**
     * Liest {@code hilfe:}, meldet fehlende Themenzeilen der Sprachdatei und meldet die
     * Umlenkung von {@code /help} an - einmal beim Start.
     */
    private void richteHilfeEin() {
        Hilfeliste.Ergebnis hilfe = Hilfeliste.ausKonfiguration(getConfig());
        hilfe.klagen().forEach(getLogger()::severe);
        hilfe.bericht().forEach(getLogger()::info);
        hilfewerte = hilfe.werte();
        nenneThemenOhneWort();
        // OHNE DIESE ZEILE lenkt hilfe.help-umlenken nichts um - der Schalter wird
        // gelesen und wirkt nicht.
        getServer().getPluginManager().registerEvents(
                new Hilfeumlenkung(() -> hilfewerte), this);
    }

    /** Uebernimmt {@code hilfe:} beim Neuladen - je geaendertem Wert eine Zeile. */
    private List<String> uebernimmHilfe(org.bukkit.configuration.ConfigurationSection datei) {
        Hilfeliste.Ergebnis hilfe = Hilfeliste.ausKonfiguration(datei);
        hilfe.klagen().forEach(getLogger()::severe);
        List<String> zeilen = new ArrayList<>(Hilfeliste.neuladezeilen(hilfewerte,
                hilfe.werte()));
        zeilen.addAll(hilfe.klagen());
        hilfewerte = hilfe.werte();
        nenneThemenOhneWort();
        return zeilen;
    }

    /**
     * Die Startpruefung der Hilfethemen [F32]: NENNT jede fehlende Zeile, schaltet aber
     * nichts ab - ohne Namen zeigt die Hilfe den Schluessel, ohne Text nur die Befehle.
     */
    private void nenneThemenOhneWort() {
        if (sprachstand == null) {
            return;
        }
        var saetze = sprachstand.buch().saetze();
        List<String> fehlen = new ArrayList<>();
        for (String thema : hilfewerte.themenliste()) {
            for (Hilfethema.Teil teil : Hilfethema.Teil.values()) {
                String pfad = new Hilfethema(thema, teil).pfad();
                if (!saetze.containsKey(pfad)) {
                    fehlen.add(pfad);
                }
            }
        }
        if (!fehlen.isEmpty()) {
            getLogger().warning("Hilfe: in der Sprachdatei fehlen " + fehlen.size()
                    + " Zeilen (ohne Namen zeigt /hilfe den Schluessel, ohne Text nur die"
                    + " Befehle): " + String.join(", ", fehlen));
        }
    }

    // --- Die Auskunft im Chat [19.12.2026, R56 J56] ----------------------------------------

    /** {@code ki_assistent:} [R56 J56] - beim Start und bei jedem Neuladen gelesen. */
    private volatile Kiwerte kiwerte = Kiwerte.VORGABE;

    /** Die Auskunft - {@code null} bis richteKiAuskunftEin (dann "geschlossen"). */
    private Kiauskunft kiauskunft;

    /**
     * DIE AUSKUNFT IM CHAT [R56 J56, Entwurf KI-Assistent 2.2 und 10]: liest
     * {@code ki_assistent:}, baut die Auskunft (OHNE Datenbank ohne Ablage - dann bleibt sie
     * zu, denn der Manager liest die Fragen aus dem Spielschema), laesst offene Fragen des
     * letzten Laufs verfallen, meldet die Zustellung beim Betreten an und den stuendlichen
     * Aufraeumlauf (eine Minute nach dem Start, dann stuendlich). Die Datenbank arbeitet im
     * Hintergrund, gesendet wird im Hauptfaden.
     */
    private void richteKiAuskunftEin() {
        Kiliste.Ergebnis gelesen = Kiliste.ausKonfiguration(getConfig());
        gelesen.klagen().forEach(getLogger()::severe);
        kiwerte = gelesen.werte();
        de.freimarken.kern.Kifrageablage ablage = datenbank == null ? null
                : new de.freimarken.daten.MariaKiFragen(datenbank);
        kiauskunft = new Kiauskunft(ablage, () -> kiwerte, () -> hilfewerte.wikiAdresse(),
                sprache, wer -> getServer().getPlayer(wer), Mitgliedsfrage::istMitglied,
                nebenfaeden(), uhr::instant, System::nanoTime,
                () -> wirtschaft == null ? java.time.ZoneId.of("Europe/Berlin")
                        : wirtschaft.werte().zeit().zone(), getLogger());
        kiauskunft.beimStart();
        getServer().getPluginManager().registerEvents(kiauskunft, this);
        getServer().getScheduler().runTaskTimer(this, kiauskunft::takt, 1_200L, 72_000L);
        getLogger().info("Auskunft (/frage): " + (kiauskunft.offen() ? "an" : "aus")
                + (ablage == null ? " - ohne Datenbank bleibt sie zu" : "") + ".");
    }

    /** Hintergrund und Hauptfaden ueber den Bukkit-Planer - Auskunft und Geschenkbote. */
    private Kiauskunft.Faeden nebenfaeden() {
        return new Kiauskunft.Faeden() {
            @Override
            public void hintergrund(Runnable arbeit) {
                if (isEnabled()) {
                    getServer().getScheduler().runTaskAsynchronously(
                            FreimarkenPlugin.this, arbeit);
                }
            }

            @Override
            public void haupt(Runnable arbeit) {
                // Ein spaeter Rueckruf nach dem Abschalten ist kein Fehler.
                if (isEnabled()) {
                    getServer().getScheduler().runTask(FreimarkenPlugin.this, arbeit);
                }
            }
        };
    }

    /** Die Nachricht zum Shop-Kauf - {@code null} bis richteGeschenkboteEin. */
    private Geschenkbote geschenkbote;

    /**
     * DIE NACHRICHT ZUM SHOP-KAUF [24.12.2026]: Zustellung sofort oder beim Betreten,
     * Aufraeumlauf im selben Takt wie die Auskunft. OHNE Datenbank ohne Ablage - der Manager
     * prueft die Ankunft in der Tabelle.
     */
    private void richteGeschenkboteEin() {
        geschenkbote = new Geschenkbote(datenbank == null ? null
                : new de.freimarken.daten.MariaGeschenkgruesse(datenbank), sprache,
                wer -> getServer().getPlayer(wer), nebenfaeden(), uhr::instant, getLogger());
        getServer().getPluginManager().registerEvents(geschenkbote, this);
        getServer().getScheduler().runTaskTimer(this, geschenkbote::takt, 1_200L, 72_000L);
    }

    /** Uebernimmt {@code ki_assistent:} beim Neuladen - je geaendertem Wert eine Zeile. */
    private List<String> uebernimmKiAssistent(
            org.bukkit.configuration.ConfigurationSection datei) {
        Kiliste.Ergebnis gelesen = Kiliste.ausKonfiguration(datei);
        gelesen.klagen().forEach(getLogger()::severe);
        List<String> zeilen = new ArrayList<>(Kiwerte.neuladezeilen(kiwerte, gelesen.werte()));
        zeilen.addAll(gelesen.klagen());
        kiwerte = gelesen.werte();
        return zeilen;
    }

    // --- Bahn E [09.12.2026, R12] ---------------------------------------------------------

    /** Baut Bahn E beim Start - einmal, nach richteBahnDEin. */
    private void richteBahnEEin() {
        richteDrachenEin();
        richteFestEin();
        richteFestTaktEin();
        // DAS STADTENDE RAEUMT DIE FESTE AB [09.12.2026, E19, Gutachten 10]: Aufgeben,
        // Raeumung und Verfall fragen denselben Haken, im Zug des Endes - VOR dem frueheren
        // Rueckweg ohne Ortsmenues. [E26] Die Absage an alle danach: gibBeimStadtende
        // (richteFestTaktEin, Festende) - im Zug nur gemerkt, einen Tick spaeter gesendet.
        if (festbuch != null && freistadtbuch != null) {
            de.freimarken.kern.Festbuch feste = festbuch;
            freistadtbuch.gibStadtende(stadt -> feste.beendeStadt(stadt));
            // [E20, Pruefer 19] Die Rueckfrage zaehlt dieselbe Festerstattung mit.
            freistadtbuch.gibFesterstattung(feste::festeBeimEnde);
        }
        // DIE FREIFAHRT ZUM FEST [09.12.2026, E21, D3]: /warp freistadt <stadt> ist frei,
        // solange in GENAU dieser Stadt ein Fest laeuft - EINE Frage in Reise.anteile.
        if (festbuch != null && reise != null) {
            reise.gibFreifahrt(Festfreifahrt.frage(this::festStadtAm, festbuch, uhr::instant));
        }
        // DAS STADTMENUE [09.12.2026, E12]: beim Ratsherrn (Figur mit menue: ratsherr) und
        // ueber /freistadt ohne Argument in einer Stadt. Die Taten gehen durch die Nahten
        // von FreistadtBefehle; die Stadtfiguren kommen als zweite Quelle der Ortsfiguren.
        // DAS STADTWAPPEN AUF DER KARTE [09.12.2026, E16]: je Kasse einmal gelesen (der
        // Zwischenspeicher sitzt im Kartenlauf), Vorrang vor dem Banner in der Stadtkarte.
        if (kartenlauf != null && wappenbuch != null) {
            de.freimarken.kern.Wappenbuch rolle = wappenbuch;
            kartenlauf.gibWappen(kasse -> rolle.eingetragen(kasse)
                    .filter(eintrag -> "stadt".equals(eintrag.art()))
                    .map(de.freimarken.kern.Wappenablage.Eintrag::wappen));
        }
        if (ortsmenues == null) {
            return;
        }
        stadtmenue = new Stadtmenue(() -> freistadtBefehle, sprache);
        Spaeter stadtSpaeter = (ticks, was) ->
                getServer().getScheduler().runTaskLater(this, was, ticks)::cancel;
        Ortsmenues stadtmenues = ortsmenues;
        stadtmenue.gibEingabe(new Dialogeingabe(sprache, stadtSpaeter, getLogger()).mitSperre(this::adresssperre),
                stadtSpaeter, stadtmenues::oeffneSeite);
        ortsmenues.melde(Stadtmenue.MENUE, stadtmenue, FreistadtBefehle.RECHT);
        if (festbuch != null) {
            // DAS STADTFEST IM STADTMENUE [09.12.2026, E18]: Seite [Stadtfest] beim Ratsherrn.
            de.freimarken.kern.Festbuch fest = festbuch;
            stadtmenue.gibFest(() -> fest, uhr::instant, this::festUhrzeit);
            // [E27] Gedrosselt gebucht: der Bucher hoert es - die Frage an DIESELBE Drossel.
            Festdrossel drossel = festdrossel;
            if (drossel != null) {
                stadtmenue.gibFestDrossel(drossel::gedrosselt);
            }
        }
        // [A39, Pruefer] Der Buendnis-Knopf beim Ratsherrn - das Buch spaet gelesen.
        stadtmenue.gibBuendnis(() -> buendnisbuch);
        if (ortsfiguren != null) {
            ortsfiguren.gibZweiteQuelle(this::stadtfigur);
        }
        // DER RATSHERR JE FREISTADT [09.12.2026, E13]: ratsherr: lesen, dann die EINE
        // Stelle stadtfigurenNeu - hier, nach Gruenden/Aufgeben (FreistadtBefehle), nach
        // einem Verfall (Verfallslauf) und nach dem Neuladen (uebernimmBahnE).
        Ratsherrliste.Ergebnis ratsherr = Ratsherrliste.ausKonfiguration(getConfig());
        ratsherr.klagen().forEach(getLogger()::severe);
        ratsherr.bericht().forEach(getLogger()::info);
        ratsherrwerte = ratsherr.werte();
        if (verfallslauf != null) {
            verfallslauf.nachVerfall(this::stadtfigurenNeu);
        }
        // DER RATSHERR JE STADT [09.12.2026, E15]: Ort und Schalter je Stadt EINMAL hier
        // lesen; danach nur der Speicher (Versetzen/Abschalten schreiben beides).
        de.freimarken.kern.Ratsherrablage ratsherrablage;
        if (datenbank != null) {
            ratsherrablage = new de.freimarken.daten.MariaRatsherr(datenbank);
        } else {
            ratsherrablage = new de.freimarken.kern.SpeicherRatsherr();
            getLogger().warning("Ratsherren: versetzte oder abgeschaltete Ratsherren liegen nur"
                    + " im Speicher - nach einem Neustart stehen alle wieder am Vorgabeort.");
        }
        de.freimarken.kern.Ratsherrorte orte = new de.freimarken.kern.Ratsherrorte(
                ratsherrablage);
        try {
            orte.lade();
        } catch (RuntimeException fehler) {
            getLogger().warning("Ratsherren: Orte je Stadt nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ") - bis zum Neustart steht jeder"
                    + " am Vorgabeort.");
        }
        ratsherrorte = orte;
        stadtmenue.gibRatsherr(orte, this::stadtfigurenNeu);
        stadtfigurenNeu();
        // DAS STADTWAPPEN [09.12.2026, E14]: Seite im Stadtmenue, Ende mit der Stadt.
        if (wappenbuch != null) {
            // [E31] Nach einer ungewissen Zahlung wartet der Besitzer - die Regel des Banners
            // (Wappensperre, A20), eine eigene Frist je Ort.
            stadtmenue.gibWappen(wappenbuch, sprache::goldmark, this::stadtwappenNeu,
                    getLogger()::warning, new Wappensperre(uhr::millis, getLogger()::warning));
        }
        if (freistadtbuch != null) {
            freistadtbuch.gibWappenEnde(this::stadtwappenWeg);
        }
    }

    /**
     * Nach einem Eintrag des Stadtwappens - auch einem UNGEWISSEN [09.12.2026, E16]: die
     * Kasse neu lesen und die Karte neu rechnen. Ohne Kartenlauf geschieht nichts.
     */
    private void stadtwappenNeu(java.util.UUID kasse) {
        Kartenlauf lauf = kartenlauf;
        if (lauf != null) {
            lauf.wappenNeu(kasse);
            lauf.jetzt(false);
        }
    }

    /**
     * DIE EINE STELLE fuer das Ende eines Stadtwappens [E14]: Aufgeben, Raeumen und Verfall
     * rufen sie ueber das Freistadtbuch. Loescht die Zeile (Traeger = Stadtkasse); das Bild
     * ist danach wieder eintragbar. Klagt nur und wirft nicht.
     */
    private void stadtwappenWeg(java.util.UUID kasse) {
        Kartenlauf lauf = kartenlauf;
        if (lauf != null) {
            lauf.wappenWeg(kasse); // E16: von der Karte, auch wenn das Loeschen scheitert
        }
        de.freimarken.kern.Wappenablage ablage = stadtwappenAblage;
        if (ablage == null || kasse == null) {
            return;
        }
        try {
            ablage.nimmZurueck(kasse, java.util.Optional.empty());
        } catch (RuntimeException | LinkageError fehler) {
            getLogger().warning("Stadtwappen: liess sich beim Ende der Stadt nicht loeschen ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - von Hand in der Tabelle wappen mit traeger = " + kasse
                    + "; bis dahin ist das Bild belegt.");
        }
    }

    /**
     * DIE EINE STELLE [E13], Muster karteNeu: stellt die Ratsherren aller Freistaedte neu -
     * je Stadt einer, Kennung aus der Stadtkasse. Eine aufgegebene Stadt steht nicht mehr
     * in {@code staedte}, also ist ihr Ratsherr danach weg. Klagt nur und wirft nicht.
     */
    private void stadtfigurenNeu() {
        Ortsfiguren figuren = ortsfiguren;
        Freistadtbuch buch = freistadtbuch;
        if (figuren == null) {
            return;
        }
        if (buch == null) {
            figuren.stelleStadtfiguren(List.of());
            return;
        }
        try {
            List<de.freimarken.kern.Parzelle> staedte = buch.staedte(
                    weltschluessel(freistadtwelt));
            de.freimarken.kern.Ratsherrorte orte = ratsherrorte;
            orte.behalteNur(staedte.stream().map(de.freimarken.kern.Parzelle::id)
                    .collect(java.util.stream.Collectors.toSet()));
            List<Figurenliste.Figur> neu = Stadtmenue.alle(staedte, buch.plan(), freistadtwelt,
                    ratsherrwerte, orte);
            int gestellt = figuren.stelleStadtfiguren(neu);
            getLogger().info("Ratsherren: " + gestellt + " von " + neu.size() + " gestellt"
                    + (gestellt < neu.size() ? " (die anderen beim Laden ihres Chunks)."
                    : "."));
        } catch (RuntimeException fehler) {
            getLogger().warning("Ratsherren: nicht neu gestellt ("
                    + fehler.getClass().getSimpleName() + ") - es bleiben die bisherigen.");
        }
    }

    /**
     * {@code /freistadt} ohne Argument [E12]: das Menue der Stadt, in der der Spieler steht -
     * {@code false} ausserhalb jeder Stadt, in einer anderen Welt oder ohne Menue (dann
     * zeigt der Befehl die Liste wie bisher).
     */
    private boolean oeffneStadtmenue(Player wer) {
        FreistadtBefehle befehle = freistadtBefehle;
        if (befehle == null || stadtmenue == null || ortsmenues == null || ortsfiguren == null
                || befehle.buch() == null || befehle.weltschluessel().isEmpty()
                || !befehle.weltschluessel().equals(wer.getWorld().getKey().asString())) {
            return false;
        }
        java.util.Optional<de.freimarken.kern.Parzelle> stadt;
        try {
            stadt = befehle.buch().stadtAn(befehle.weltschluessel(),
                    wer.getLocation().getBlockX(), wer.getLocation().getBlockZ());
        } catch (RuntimeException fehler) {
            return false;
        }
        // Auch ohne Ratsherrn (abgeschaltet) oeffnet /freistadt das Menue [E15].
        return stadt.isPresent() && ortsmenues.oeffneSeite(wer, Stadtmenue.menuefigur(
                stadt.get(), befehle.buch().plan(), freistadtwelt, ratsherrwerte, ratsherrorte),
                Figurmenue.START);
    }

    /** Die zweite Quelle der Ortsfiguren [E12]: die Stadtfigur zu einer Kennung - oder null. */
    private Figurenliste.Figur stadtfigur(String id) {
        FreistadtBefehle befehle = freistadtBefehle;
        if (befehle == null || befehle.buch() == null || befehle.weltschluessel().isEmpty()
                || id == null || !id.startsWith(Stadtmenue.KENNUNG)) {
            return null;
        }
        try {
            return Stadtmenue.figurZu(id, befehle.buch().staedte(befehle.weltschluessel()),
                    befehle.buch().plan(), freistadtwelt, ratsherrwerte, ratsherrorte);
        } catch (RuntimeException fehler) {
            return null;
        }
    }

    /**
     * Uebernimmt die neu gelesene Datei fuer Bahn E - im Neuladen nach Bahn D.
     *
     * @return die Zeilen fuer die Neulade-Antwort
     */
    private List<String> uebernimmBahnE(org.bukkit.configuration.ConfigurationSection datei) {
        // ratsherr: [E13] - je geaendertem Wert eine Zeile, dazu die Klagen; dann neu stellen.
        Ratsherrliste.Ergebnis ratsherr = Ratsherrliste.ausKonfiguration(datei);
        ratsherr.klagen().forEach(getLogger()::severe);
        List<String> zeilen = new ArrayList<>(Ratsherrliste.neuladezeilen(ratsherrwerte,
                ratsherr.werte()));
        zeilen.addAll(ratsherr.klagen());
        ratsherrwerte = ratsherr.werte();
        // stadtfest: [E17] - je geaendertem Wert eine Zeile, dazu die Klagen.
        Festliste.Ergebnis fest = Festliste.ausKonfiguration(datei);
        fest.klagen().forEach(getLogger()::severe);
        zeilen.addAll(Festliste.neuladezeilen(festwerte, fest.werte()));
        zeilen.addAll(fest.klagen());
        festwerte = fest.werte();
        // drachenfluege: [E40] - je geaendertem Wert eine Zeile, dazu die Klagen (auch die
        // Preisregel gegen die NEUEN Reisekosten). Laufende Fluege behalten ihre Route.
        Drachenliste.Ergebnis drachen = Drachenliste.ausKonfiguration(datei,
                drachenReisekosten(), ankunftsweltName);
        drachen.klagen().forEach(getLogger()::severe);
        zeilen.addAll(Drachenliste.neuladezeilen(drachenwerte, drachen.werte()));
        zeilen.addAll(drachen.klagen());
        drachenwerte = drachen.werte();
        stadtfigurenNeu();
        return zeilen;
    }

    /** Beendet die Laeufe der Bahn E - im Abschalten, vor allem anderen Abbau. */
    private void beendeBahnE() {
        // [E40] Wer fliegt, landet sicher am Ziel - vor allem anderen Abbau.
        if (drachenTakt != null) {
            drachenTakt.cancel();
            drachenTakt = null;
        }
        if (drachenflug != null) {
            drachenflug.landeAlle();
        }
        if (festTaktLauf != null) {
            festTaktLauf.cancel();
            festTaktLauf = null;
        }
        if (festleiste != null) {
            festleiste.leere();
            festleiste = null;
        }
    }
    /**
     * Das Stadtfest [09.12.2026, E17, J3]: {@code stadtfest:} lesen, Festbuch auf Stadtkasse
     * und Zug; die Steuerschuld der Stadt sperrt das Buchen. Ohne Datenbank im Speicher.
     */
    private void richteFestEin() {
        Festliste.Ergebnis fest = Festliste.ausKonfiguration(getConfig());
        fest.klagen().forEach(getLogger()::severe);
        fest.bericht().forEach(getLogger()::info);
        festwerte = fest.werte();
        if (stadtkasse == null || zug == null) {
            getLogger().warning("Stadtfest: ohne Stadtkasse oder Zug - kein Festbuch.");
            return;
        }
        de.freimarken.kern.Festablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaFeste(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherFeste();
            getLogger().warning("Stadtfest: Feste liegen nur im Speicher - nach einem Neustart"
                    + " sind gebuchte Feste vergessen (das Geld bleibt abgebucht).");
        }
        festbuch = new de.freimarken.kern.Festbuch(ablage, () -> festwerte, stadtkasse, zug);
        festablage = ablage;
        festbuch.gibSteuersperre(steuerweiche);
    }

    /**
     * Der Takt des Stadtfests [09.12.2026, E18]: Festbuch.takt alle fuenf Sekunden im
     * Hauptfaden (die Ablage ist die Datenbank), je Wechsel genau EINE Ansage an alle. Ein
     * EIGENER runTaskTimer, nie der Bankfach-Mitlaeufer.
     */
    private void richteFestTaktEin() {
        if (festbuch == null || sprache == null) {
            return;
        }
        Festansage ansage = new Festansage(sprache);
        de.freimarken.kern.Festbuch buch = festbuch;
        // DIE ANKUENDIGUNG [10.12.2026, E23]: ein Fest mit Mindestvorlauf hoeren alle bei der
        // Buchung - EINMAL, ueber dieselbe Sendestelle; nie im Takt, also nie nach Neustart.
        // [E24] Ein Fehler darin kippt die Buchung nicht, hinterlaesst aber eine Zeile mit Typ.
        // [E25, Pruefer 23] DIE DROSSEL: je Stadt hoechstens eine Ansage in
        // stadtfest.ansage-abstand-stunden (heutiger Wert); gedrosselt bleibt das Fest gebucht,
        // still, mit EINER Protokollzeile. Ein Neuladen laesst sie stehen. [A37] Letzte Ansage
        // je Kasse und Buchungszeit stehen in der Drosselablage und kommen beim Bau zurueck -
        // ein Neustart setzt den Abstand nicht zurueck.
        Festdrossel drossel = new Festdrossel(uhr::instant, drosselzeiten(),
                getLogger()::warning);
        festdrossel = drossel;
        // [Abschluss 34, Nutzer] DER HINWEIS AN DEN STADTBESITZER: hielt die Drossel die
        // Erinnerung an sein Fest an, liest er es - sofort oder beim naechsten Beitritt, je Fest
        // einmal (Spalte besitzer_hinweis). EIN Sendeweg (Festhinweis.liefere) fuer beide.
        Festhinweis besitzerhinweis = new Festhinweis(festablage, sprache, buch::werte,
                this::festStadtbesitzer, wer -> getServer().getPlayer(wer), this::festUhrzeit);
        drossel.gibErinnerungGedrosselt(besitzerhinweis::gedrosselt);
        getServer().getPluginManager().registerEvent(
                org.bukkit.event.player.PlayerJoinEvent.class, new org.bukkit.event.Listener() {
                }, org.bukkit.event.EventPriority.MONITOR, (zuhoerer, ereignis) -> {
                    if (ereignis instanceof org.bukkit.event.player.PlayerJoinEvent da) {
                        try {
                            besitzerhinweis.liefere(da.getPlayer());
                        } catch (RuntimeException fehler) {
                            getLogger().warning("Stadtfest: Hinweis an den Besitzer nicht"
                                    + " zugestellt (" + fehler.getClass().getSimpleName()
                                    + ": " + fehler.getMessage() + ") - er kommt beim"
                                    + " naechsten Beitritt wieder.");
                        }
                    }
                }, this);
        buch.gibNachBuchung(fest -> {
            try {
                // [E31] Zeilen, Drossel, Senden und ERST DANN angesagt - in Festansage.kuendige.
                // [E32] Die Sendestelle faengt je Empfaenger; sie wirft nur, wenn ALLE warfen.
                ansage.kuendige(fest, buch.werte(), drossel, this::festUhrzeit,
                        getLogger()::info,
                        zeilen -> Festansage.sende(getServer().getOnlinePlayers(), zeilen,
                                getLogger()::warning));
            } catch (RuntimeException fehler) {
                getLogger().warning("Die Ankuendigung des Stadtfests " + fest.id()
                        + " fiel aus (" + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ").");
            }
        });
        // DIE ABSAGE AN ALLE [10.12.2026, E24]: die gelungene Absage hoeren alle - [E25] nur,
        // wenn DIESES Fest angesagt wurde (die Drossel merkt es); danach ist es vergessen.
        buch.gibNachAbsage(fest -> {
            try {
                if (drossel.absage(fest)) {
                    Festansage.sende(getServer().getOnlinePlayers(), ansage.absage(fest,
                            this::festUhrzeit), getLogger()::warning);
                }
            } catch (RuntimeException fehler) {
                getLogger().warning("Die Absage-Ansage des Stadtfests " + fest.id()
                        + " fiel aus (" + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ").");
            }
        });
        // [E26, Nutzer] DAS STADTENDE SAGT AB: Aufgeben, Raeumung und Verfall sagen im Zug ab
        // (gibStadtende in richteBahnEEin) - dort nur merken, gesendet wird einen Tick spaeter,
        // wenn das Fest frisch gelesen wirklich abgesagt ist; dieselbe Drossel, dieselbe Ansage.
        Festende festende = new Festende(drossel,
                aufgabe -> getServer().getScheduler().runTask(this, aufgabe), buch::lies,
                fest -> Festansage.sende(getServer().getOnlinePlayers(), ansage.absage(fest,
                        this::festUhrzeit), getLogger()::warning), getLogger()::warning);
        buch.gibBeimStadtende(festende::merke);
        // DAS STADTFEST IM KALENDER [10.12.2026, E24]: EIN Abgleich je Takt - offen und neu
        // schreiben, nicht mehr offen aus dem Kalender nehmen; deckt Buchung, ungewisse
        // Buchung, Absage, Stadtende und Neustart.
        Festkalender kalender = terminablage == null ? null : new Festkalender(terminablage,
                sprache, this::festUhrzeit, getLogger()::warning);
        Festleiste leiste = new Festleiste(sprache);
        festleiste = leiste;
        festTaktLauf = getServer().getScheduler().runTaskTimer(this, () -> {
            try {
                for (de.freimarken.kern.Festbuch.Wechsel w : buch.takt(uhr.instant())) {
                    Festansage.sende(getServer().getOnlinePlayers(), ansage.zeilen(w),
                            getLogger()::warning);
                }
                // [E21] Die Leiste NACH dem Wechsel: Ein eben beendetes Fest ist schon weg.
                java.time.Instant jetzt = uhr.instant();
                leiste.takt(getServer().getOnlinePlayers(),
                        wer -> festStadtAm(wer.getLocation()), buch.laufende(jetzt), jetzt);
            } catch (RuntimeException fehler) {
                // Nicht lesbar: lieber keine Leiste als eine falsche Restzeit.
                leiste.leere();
                getLogger().warning("Stadtfest-Takt gestoert (" + fehler.getClass()
                        .getSimpleName() + ": " + fehler.getMessage() + ") - naechster Takt"
                        + " versucht es erneut.");
            }
            // [E25] DIE ERINNERUNG erinnerung-stunden vor Beginn, mit EIGENEM Fang; der
            // Einmal-Riegel ist die Zeit (Festdrossel.erinnerungen), dieselbe Sendestelle.
            // [E31] Davor holt Festansage.erinnere nach, was ein Wurf beim Senden liegen liess -
            // [E32] hoechstens stadtfest.nachhol-versuche Mal, dann EINE Warnzeile. [E33] Je Fest
            // ein eigener Fang, die Erinnerungen laufen immer; der Wurf kommt erst am Ende hier an.
            try {
                ansage.erinnere(buch.offene(), buch.werte(), drossel, this::festUhrzeit,
                        getLogger()::info, getLogger()::warning,
                        zeilen -> Festansage.sende(getServer().getOnlinePlayers(), zeilen,
                                getLogger()::warning));
            } catch (RuntimeException fehler) {
                getLogger().warning("Stadtfest-Erinnerung gestoert (" + fehler.getClass()
                        .getSimpleName() + ": " + fehler.getMessage() + ") - naechster Takt"
                        + " versucht es erneut.");
            }
            // [E24] Eigener Fang: Eine Kalenderstoerung leert die Festleiste nicht.
            if (kalender != null) {
                try {
                    kalender.abgleich(buch.offene(), uhr.instant());
                } catch (RuntimeException fehler) {
                    getLogger().warning("Stadtfest-Kalender gestoert (" + fehler.getClass()
                            .getSimpleName() + ": " + fehler.getMessage() + ") - naechster"
                            + " Takt versucht es erneut.");
                }
            }
        }, 100L, 100L);
    }

    /** Ein Zeitpunkt als Uhrzeit in der Zone der Wirtschaft - fuer das Stadtmenue [E18]. */
    private String festUhrzeit(java.time.Instant zeitpunkt) {
        return Stadtmenue.festZeit(zeitpunkt, wirtschaft.werte().zeit().zone());
    }

    /**
     * Zur Stadtkasse der Besitzer der Stadt [Abschluss 34] - fuer den Hinweis an ihn.
     * [43c-n] SICHER weg ist die Stadt nur, wenn das Freistadtbuch offen ist und unter dem
     * heutigen Weltschluessel Staedte stehen, aber keine mit dieser Kasse. Ohne Buch oder
     * ohne jede Stadt in der Welt (falsche freistaedte.welt, geaenderter Schluessel) ist es
     * UNKLAR, und der Hinweis wartet - ein Start mit fehlerhafter Welt loescht nichts.
     */
    private Festhinweis.Besitz festStadtbesitzer(java.util.UUID kasse) {
        Freistadtbuch fb = freistadtbuch;
        if (fb == null) {
            return Festhinweis.Besitz.UNKLAR;
        }
        java.util.List<Parzelle> staedte = fb.staedte(weltschluessel(freistadtwelt));
        if (staedte.isEmpty()) {
            return Festhinweis.Besitz.UNKLAR;
        }
        return staedte.stream().filter(stadt -> kasse.equals(stadt.kasse())).findFirst()
                .map(stadt -> Festhinweis.Besitz.von(stadt.eigentuemer()))
                .orElse(Festhinweis.Besitz.WEG);
    }

    /**
     * Die Freistadt an einem Ort [E21] - fuer Freifahrt und Festleiste dieselbe Frage; leer in
     * einer anderen Welt, ausserhalb jeder Stadt oder ohne Freistadtbuch.
     */
    private java.util.Optional<de.freimarken.kern.Parzelle> festStadtAm(
            org.bukkit.Location ort) {
        Freistadtbuch buch = freistadtbuch;
        if (buch == null || ort == null || ort.getWorld() == null) {
            return java.util.Optional.empty();
        }
        String welt = weltschluessel(freistadtwelt);
        if (!welt.equals(ort.getWorld().getKey().asString())) {
            return java.util.Optional.empty();
        }
        return buch.stadtAn(welt, ort.getBlockX(), ort.getBlockZ());
    }

    /**
     * DIE DRACHENFLUEGE [11.12.2026, E40, Plan Anhang B]: drachenfluege: lesen (mit der
     * Preisregel gegen die Reisekosten), Ablage (MariaDB oder Speicher), Drachenbuch auf der
     * Goldkasse mit der Steuersperre, der Flug als Sprung der Reise, das Menue des
     * Drachenwarts (Figur mit menue: drachenflug) und der Takt. Ohne Ortsmenues, Reise oder
     * Goldkasse gibt es keine Drachenfluege.
     */
    private void richteDrachenEin() {
        Drachenliste.Ergebnis liste = Drachenliste.ausKonfiguration(getConfig(),
                drachenReisekosten(), ankunftsweltName);
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        drachenwerte = liste.werte();
        if (ortsmenues == null || goldkasse == null || zug == null) {
            getLogger().warning("Drachenfluege: ohne Ortsmenues, Goldkasse oder Zug - der"
                    + " Drachenwart fliegt nicht.");
            return;
        }
        de.freimarken.kern.Drachenablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaDrachen(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherDrachen();
            getLogger().warning("Speicherbetrieb: Die DRACHENFLUG-Freischaltungen liegen nur im"
                    + " Speicher - nach einem Neustart sind sie weg.");
        }
        de.freimarken.kern.Drachenbuch drachenbuch = new de.freimarken.kern.Drachenbuch(ablage,
                goldkasse, zug, () -> drachenwerte, uhr::instant);
        drachenbuch.gibSteuersperre(steuerweiche);
        drachenflug = new Drachenflug(this, () -> drachenwerte, sprache,
                (wer, sekunden) -> {
                    Kampfmerker merker = kampfmerker;
                    return merker == null ? java.util.Optional.empty()
                            : merker.rest(wer, uhr.instant(), sekunden);
                },
                wer -> {
                    Rennleitung leitung = rennleitung;
                    return leitung != null && leitung.faehrt(wer);
                }, this::eigeneWelt, () -> reise, uhr::millis, getLogger());
        getServer().getPluginManager().registerEvents(drachenflug, this);
        Drachenflug flug = drachenflug;
        drachenTakt = getServer().getScheduler().runTaskTimer(this, flug::takt, 1L, 1L);
        ortsmenues.melde("drachenflug", new Drachenmenue(drachenbuch, sprache::betrag,
                sprache::goldmark).alsOrtsseite(this::eigeneWelt, sprache, flug),
                RECHT_DRACHENFLUG);
    }

    /** Das Recht des Drachenwarts [E40] - fuer jeden (plugin.yml). */
    static final String RECHT_DRACHENFLUG = "freimarken.drachenflug";

    /** Die Reisekosten fuer die Preisregel der Drachenfluege - null vor der Wirtschaft. */
    private de.freimarken.kern.Reisekostenwerte drachenReisekosten() {
        return wirtschaft == null ? null : wirtschaft.werte().reisekosten();
    }


    // BAHN-E-METHODEN: neue Methoden direkt UEBER dieser Zeile

    // --- Bahn V45 [13.12.2026]: die Hochwald-Sicherung -----------------------------------

    /**
     * DIE HOCHWALD-SICHERUNG [13.12.2026, V45, Plan 8.2]: hochwald.sicherung lesen, Ablage
     * (MariaDB oder Speicher), Buch mit der Steuersperre, alle Sicherungen in den Speicher,
     * die Ortsregel fuer die Schutzwache und {@code /hochwald}. Fehlt die Welt, gibt es
     * keine Wache (Freibau ueberall) und der Befehl sagt es. Kann das Buch nicht laden,
     * ist der ganze Hochwald zu - die sichere Richtung.
     */
    private void richteHochwaldEin() {
        Hochwaldliste.Ergebnis liste = Hochwaldliste.ausKonfiguration(getConfig());
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        hochwaldwerte = liste.werte();
        hochwaldweltName = liste.welt();
        World welt = welten.get(hochwaldweltName);
        if (welt == null || kasse == null || zug == null) {
            getLogger().severe(Hochwaldliste.PFAD_WELT + " ist " + hochwaldweltName
                    + ", und diese Welt steht nicht im Abschnitt welten: (oder Kasse/Zug"
                    + " fehlen) - /hochwald bleibt ohne Wirkung, im Hochwald gilt Freibau"
                    + " ohne Sicherungen.");
            hochwaldBefehle = new HochwaldBefehle(null, sprache,
                    weltschluessel(hochwaldweltName), null, this);
            return;
        }
        de.freimarken.kern.Sicherungsablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaSicherungen(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherSicherungen();
            getLogger().warning("Speicherbetrieb: Die HOCHWALD-SICHERUNGEN liegen nur im"
                    + " Speicher - nach einem Neustart sind sie weg.");
        }
        String schluessel = weltschluessel(hochwaldweltName);
        de.freimarken.kern.Hochwaldbuch hochwaldbuch =
                new de.freimarken.kern.Hochwaldbuch(ablage, kasse, zug, () -> hochwaldwerte,
                        liste.werte().feldgroesse());
        hochwaldbuch.gibSteuersperre(steuerweiche);
        // V45-Nacharbeit: kein Kauf ueber fremdem Bau - alles, was das Blockbuch noch weiss.
        if (blockbuchablage != null) {
            hochwaldbuch.gibFremdbau(de.freimarken.kern.Fremdbau.ausBlockbuch(
                    blockbuchablage, uhr::instant, () -> blockbuchwerte.fristTage(),
                    () -> rueckweggrenzen.hoechsteBloecke()));
        } else {
            // Ohne Blockbuch nicht nachsehbar: die sichere Richtung, kein Verkauf.
            hochwaldbuch.gibFremdbau((w, feld, k) -> {
                throw new IllegalStateException("kein Blockbuch");
            });
        }
        if (!blockbuchwerte.schreibt(schluessel, de.freimarken.kern.Blocktat.SETZEN, true,
                "stone")) {
            getLogger().warning("Das Blockbuch schreibt im Hochwald kein 'setzen' - die"
                    + " Kaufsperre ueber fremdem Bau sieht dort nichts. Bitte blockbuch.welten"
                    + " (oder blockbuch.taten) fuer " + hochwaldweltName + " pruefen.");
        }
        try {
            hochwaldbuch.lade();
        } catch (RuntimeException fehler) {
            getLogger().log(java.util.logging.Level.SEVERE, "Die Hochwald-Sicherungen sind"
                    + " nicht lesbar - im Hochwald wird bis zum naechsten Start JEDES Bauen"
                    + " abgelehnt. Ein stilles Ja liesse jeden in jeder Sicherung abbauen.",
                    fehler);
            hochwaldwache = new Hochwaldwache(null, weltschluessel(hochwaldweltName),
                    sprache);
            hochwaldBefehle = new HochwaldBefehle(null, sprache,
                    weltschluessel(hochwaldweltName), null, this);
            return;
        }
        hochwaldwache = new Hochwaldwache(hochwaldbuch, weltschluessel(hochwaldweltName),
                sprache);
        hochwaldBefehle = new HochwaldBefehle(hochwaldbuch, sprache,
                weltschluessel(hochwaldweltName),
                welt::getSpawnLocation, this);
        getLogger().info("Hochwald-Sicherung aktiv in " + schluessel + ": "
                + hochwaldbuch.anzahl() + " Sicherungen, Felder zu "
                + hochwaldbuch.feldgroesse() + " Bloecken; darin baut nur der Eigentuemer, sonst"
                + " Freibau.");
    }

    /** hochwald.sicherung beim Neuladen - Feldgroesse und Welt erst nach einem Neustart. */
    private List<String> uebernimmHochwald(
            org.bukkit.configuration.ConfigurationSection datei) {
        Hochwaldliste.Ergebnis neu = Hochwaldliste.ausKonfiguration(datei);
        neu.klagen().forEach(getLogger()::severe);
        List<String> zeilen = new java.util.ArrayList<>(Hochwaldliste.neuladezeilen(
                hochwaldwerte, hochwaldweltName, neu));
        zeilen.addAll(neu.klagen());
        hochwaldwerte = Hochwaldliste.mitStartfeld(neu.werte(),
                hochwaldwerte.feldgroesse());
        return zeilen;
    }
    // BAHN-V45-METHODEN: neue Methoden direkt UEBER dieser Zeile

    /**
     * DIE GEGNER [12.12.2026, Q45, Minibosse G1+G2]: gegner.yml lesen, Ablage (MariaDB oder
     * Speicher), Erstattung offener Lockmittel-Kaempfe, Gegnerwache. Die Ortsregel fragt
     * dieselben Zustaendigkeiten wie die Weltregeln (bauwelten), das offene Meer nach dem
     * Inselplan und die Insel-Stufe der Wolkeninsel.
     */
    private void richteGegnerEin() {
        de.freimarken.kern.Gegnerleser.Weltlage lage = Gegnerwerk.weltlage(getConfig());
        gegnerwerk = new Gegnerwerk(this, lage);
        // [Y47] Beute gegen die Ankaufschilder des Bundes - bei Start und Neuladen.
        gegnerwerk.gibAnkauf(this::bundankaufpreise);
        if (kasse == null || zug == null) {
            getLogger().warning("Gegner: ohne Kasse oder Zug erscheinen keine Gegner.");
            return;
        }
        de.freimarken.kern.Gegnerablage ablage;
        if (datenbank != null) {
            ablage = new de.freimarken.daten.MariaGegner(datenbank);
        } else {
            ablage = new de.freimarken.kern.SpeicherGegner();
            getLogger().warning("Speicherbetrieb: Abklingzeiten und Kaempfe der GEGNER liegen"
                    + " nur im Speicher - nach einem Neustart sind sie weg.");
        }
        Map<String, String> namen = new java.util.HashMap<>();
        for (String name : angaben.keySet()) {
            namen.put(weltschluessel(name), name);
        }
        de.freimarken.kern.Inselplan plan = de.freimarken.kern.Inselplan.hafenwerder();
        Gegnerwache.Ortsfrage frage = new Gegnerwache.Ortsfrage() {
            @Override
            public de.freimarken.kern.Gegnerort.Lage lage(String welt) {
                String schluessel = weltschluessel(welt);
                Zustaendigkeit wer = bauwelten.get(schluessel);
                Weltangabe angabe = angaben.get(welt);
                boolean inseln = angabe != null && angabe.art() == Weltangabe.Art.INSELN;
                return new de.freimarken.kern.Gegnerort.Lage() {
                    @Override
                    public java.util.Optional<Einheit> einheit(int x, int z) {
                        return wer == null ? sicherungAn(schluessel, x, z)
                                : wer.fuer(schluessel, x, z);
                    }

                    @Override
                    public boolean ganzGebaut() {
                        return wer != null && wer.ganzGebaut();
                    }

                    @Override
                    public boolean imFrieden() {
                        return lage.frieden().contains(welt);
                    }

                    @Override
                    public boolean istEigen(Einheit e, java.util.UUID spieler, int x,
                                            int z) {
                        Wolkenbuch wb = wolkenbuch;
                        return wb != null && wb.darfBauen(schluessel, spieler, x, z);
                    }

                    @Override
                    public boolean offenesMeer(int x, int z) {
                        return inseln && plan.feldBei(x, z)
                                == de.freimarken.kern.Inselplan.Feld.OFFENES_MEER;
                    }
                };
            }

            @Override
            public int inselstufe(String welt, int x, int z, java.util.UUID spieler) {
                Wolkenbuch wb = wolkenbuch;
                ZwischenspeicherWolken staende = wolkenstaende;
                if (wb == null || staende == null || spieler == null) {
                    return -1;
                }
                try {
                    return wb.inselAn(weltschluessel(welt), x, z)
                            .filter(p -> p.darfBauen(spieler))
                            .map(p -> staende.stand(p.id()).stufe()).orElse(-1);
                } catch (RuntimeException stoerung) {
                    return -1;
                }
            }
        };
        // [R49b F49c] Das Abholfach fuer die Wither-Erstattung nach einem Absturz - baue
        // erstattet schon beim Start, vor der Anbindung der Wache.
        gegnerwerk.gibFach(this::legeGegnererstattung);
        gegnerwache = gegnerwerk.baue(ablage, kasse, zug, () -> sprache,
                w -> namen.get(w.key().asString()), frage, uhr::millis, uhr::instant);
        // Zweitkonten, Jaeger und Abholfach [Q45 G4] - dieselben Ablagen wie ueberall.
        gegnerwache.gibAnbindung(new Gegnerwache.Anbindung() {
            @Override
            public java.util.Set<java.util.UUID> teilen(java.util.UUID spieler) {
                java.util.Set<java.util.UUID> aus = new java.util.LinkedHashSet<>();
                adressablage().teilen(spieler).forEach(e -> aus.add(e.spieler()));
                return aus;
            }

            @Override
            public boolean haeltBeruf(java.util.UUID spieler, String beruf) {
                Berufsablage b = berufsablage;
                return b != null && b.lies(spieler).berufe().contains(beruf);
            }

            @Override
            public List<String> verleihe(java.util.UUID spieler, List<String> kosmetik) {
                // Dieselbe Regel wie Jagd und Bundesprojekte: nur Spielerkosmetik, nur frei.
                List<String> neu = new java.util.ArrayList<>();
                for (String schluessel : kosmetik) {
                    java.util.Optional<de.freimarken.kern.Kosmetikposten> posten =
                            wirtschaft.werte().muenzhaus().kosmetik().posten(schluessel);
                    if (posten.isEmpty() || posten.get().art().traeger()
                            != de.freimarken.kern.Kosmetikart.Traeger.SPIELER) {
                        getLogger().severe("Gegner: Titel " + schluessel + " steht nicht als"
                                + " Spielerkosmetik unter muenzhaus.kosmetik.posten - nicht"
                                + " vergeben.");
                        continue;
                    }
                    de.freimarken.kern.Kosmetikposten ware = posten.get();
                    if (kosmetikablage.erwirb(new de.freimarken.kern.Kosmetikstueck(spieler,
                            ware.art(), ware.schluessel(), spieler, 0L, uhr.instant()))) {
                        neu.add(ware.schluessel());
                    }
                }
                return neu;
            }

            @Override
            public void insFach(java.util.UUID spieler,
                                List<org.bukkit.inventory.ItemStack> stuecke) {
                Abholablage fach = abholablage;
                if (fach == null) {
                    throw new IllegalStateException("kein Abholfach");
                }
                List<de.freimarken.kern.Abholgut> gut = new java.util.ArrayList<>();
                for (org.bukkit.inventory.ItemStack s : stuecke) {
                    gut.add(new de.freimarken.kern.Abholgut(Ladenware.beschriftung(s),
                            Ladenware.alsText(s)));
                }
                fach.lege(spieler, "gegner", uhr.instant(), gut);
            }
        });
        getServer().getPluginManager().registerEvents(gegnerwache, this);
        gegnerwache.starte();
        // [B48] Der Wochenbeste Bezwinger - ein spaeter Mitfahrer im Spielzeittakt; dieselbe
        // Ablage, Kasse und derselbe Zug wie die Siege, Titel ueber dieselbe Anbindung. Die
        // Spielzeitwache entsteht erst NACH dieser Methode (richteSpielzeitEin) - sie nimmt
        // ihn gleich nach ihrem Bau auf.
        if (gegnerwerk.buch() != null) {
            Gegnerwerk werk = gegnerwerk;
            Gegnerwache.Anbindung titelweg = gegnerwache.anbindung();
            bezwingertakt = new Bezwingertakt(
                    new de.freimarken.kern.Bezwingerwoche(werk.buch().ablage(), kasse, zug),
                    werk::werte, () -> wirtschaft.werte().zeit().zone(), titelweg::verleihe,
                    schluessel -> wirtschaft.werte().muenzhaus().kosmetik().posten(schluessel)
                            .filter(p -> p.art().traeger()
                                    == de.freimarken.kern.Kosmetikart.Traeger.SPIELER)
                            .isPresent(),
                    () -> sprache, uhr, getServer()::getOnlinePlayers,
                    wer -> getServer().getPlayer(wer), Spielername::von, getLogger());
        }
        // [Y47] Die Chronik liest die Siege - dieselbe Ablage, die Werte von jetzt.
        if (chroniklauf != null) {
            Gegnerwerk werk = gegnerwerk;
            chroniklauf.gibGegner(() -> werk.buch() == null ? null : werk.buch().ablage(),
                    werk::werte, welt -> {
                        Weltangabe angabe = angaben.get(welt);
                        return angabe == null ? null : angabe.anzeigename();
                    });
        }
        // Der Lockmittel-Haendler [Q45 G3]: Figur mit menue: lockmittel, Ort von der Bauseite.
        if (ortsmenues != null) {
            Gegnerwerk werk = gegnerwerk;
            ortsmenues.melde("lockmittel", new Lockmittelmenue(werk::werte, sprache::betrag)
                    .alsOrtsseite(), LockmittelBefehle.RECHT);
        } else {
            getLogger().severe("Gegner: kein Ortsmenue - der Lockmittel-Haendler bleibt stumm;"
                    + " /lockmittel geht weiter.");
        }
    }
    /**
     * Die Ankaufschilder des Bundes [Y47]: Material (wie in /give) -> der beste Preis je
     * Stueck. Leer, solange die Shops nicht gelesen sind.
     */
    private Map<String, de.freimarken.kern.Gegnerankauf.Preis> bundankaufpreise() {
        if (shopablage == null || !shopablage.istGefuellt()) {
            return new java.util.TreeMap<>();
        }
        return bundankaufpreise(shopablage.alle(), Shopware::materialVon,
                shop -> getLogger().fine("Gegner: Bundschild " + shop.schluessel()
                        + " nicht lesbar - nicht verglichen."));
    }

    /**
     * Die Ankaufpreise des Bundes aus diesen Shops [G48]: das MATERIAL der Ware zaehlt, auch
     * bei einer Besonderheit (Name, Verzauberung) - ein Bundschild fuer ein verzaubertes
     * Schwert kauft ein Schwert. Eine unlesbare Ware (Material {@code null}) faellt weg und
     * wird gemeldet.
     *
     * @param material die Ware als Material ({@code Shopware::materialVon}), in den Proben
     *                 eine Tafel
     */
    static Map<String, de.freimarken.kern.Gegnerankauf.Preis> bundankaufpreise(
            Iterable<Kistenshop> shops,
            java.util.function.Function<de.freimarken.kern.Warenprobe, String> material,
            java.util.function.Consumer<Kistenshop> unlesbar) {
        Map<String, de.freimarken.kern.Gegnerankauf.Preis> aus = new java.util.TreeMap<>();
        for (Kistenshop shop : shops) {
            if (!Bundankauf.istAnkaufstand(shop, Handelsart.KUNDE_VERKAUFT)
                    || !shop.kauftWare()) {
                continue;
            }
            String m = de.freimarken.kern.Gegnerankauf.material(material.apply(shop.ware()));
            if (m == null) {
                unlesbar.accept(shop);
                continue;
            }
            aus.merge(m, new de.freimarken.kern.Gegnerankauf.Preis(shop.verkaufpreis(),
                    shop.menge()), de.freimarken.kern.Gegnerankauf.Preis::hoeher);
        }
        return aus;
    }
    // BAHN-Q45-METHODEN: neue Methoden direkt UEBER dieser Zeile

    /**
     * DIE GRENZEN JE CHUNK [11.12.2026, F40]: liest {@code chunkgrenzen:} und meldet die
     * Wache an - IMMER, auch bei {@code an: false}: Ein Neuladen kann sie einschalten.
     */
    private void richteChunkgrenzeEin() {
        uebernimmChunkgrenze(getConfig(), true);
        getServer().getPluginManager().registerEvents(
                new Chunkgrenzwache(() -> chunkgrenzwerte, () -> sprache), this);
    }

    /**
     * Liest {@code chunkgrenzen:} [F40] - beim Start und bei jedem Neuladen. Klagen und
     * Berichtzeile ins Protokoll; beim Neuladen je geaenderter Wert eine Zeile und die
     * Klagen in die Antwort.
     */
    private List<String> uebernimmChunkgrenze(
            org.bukkit.configuration.ConfigurationSection datei, boolean start) {
        var abschnitt = datei.getConfigurationSection("welten");
        Set<String> namen = abschnitt == null ? Set.of() : abschnitt.getKeys(false);
        Chunkgrenze.Ergebnis liste = Chunkgrenze.ausKonfiguration(datei, namen,
                this::weltschluessel);
        liste.klagen().forEach(getLogger()::severe);
        liste.bericht().forEach(getLogger()::info);
        List<String> antwort = new java.util.ArrayList<>();
        if (!start) {
            List<String> neu = Chunkgrenze.neuladezeilen(chunkgrenzwerte, liste.werte());
            neu.forEach(getLogger()::info);
            antwort.addAll(neu);
            antwort.addAll(liste.klagen());
        }
        chunkgrenzwerte = liste.werte();
        return antwort;
    }

    // ==================================================== RUNDE 49 [13.12.2026, N49]
    // Die Naehte der Runde 49 (Plan entwurf_r49_plan.md 3.2): Anmeldung, Leser, Bericht
    // und Beenden je Bahn UEBER ihrem Anker. Das Geruest tut nichts.

    /**
     * DIE ANMELDUNG DER RUNDE 49 - einmal beim Start, nach den Gegnern (richteGegnerEin),
     * dem Hochwald und den Chunkgrenzen, VOR dem Bau der Spielzeitwache. Je Bahn ein
     * Aufruf ihrer eigenen Methode UEBER ihrem Anker (Muster richteBahnAEin). C steht vor
     * D und E: deren Wachen fragen die Fassade {@code farmschutz}. Bahn H meldet sich
     * hinter dem Bau der Spielzeitwache an (eigener Anker in richteSpielzeitEin).
     */
    private void richteRunde49Ein() {
        //
        // Bahn A - Vanilla-Kern und Dateien (gegner.yml: Stufe vanilla, Takt, Toepfe, Titel).
        //
        // BAHN-A-R49: Anmeldung - ein Aufruf je Zeile - direkt UEBER dieser Zeile
        //
        // Bahn B - Weltschutz (Weltwache, Hochwaldwache, Ortsfiguren, Spielregeln je Welt).
        //
        richteWeltschutzEin();
        // BAHN-B-R49: Anmeldung - ein Aufruf je Zeile - direkt UEBER dieser Zeile
        //
        // Bahn C - Farmschutz-Kern und Ertrag (die Fassade farmschutz, Verdienst, Blockbuch).
        //
        richteFarmschutzEin();
        // BAHN-C-R49: Anmeldung - ein Aufruf je Zeile - direkt UEBER dieser Zeile
        //
        // Bahn D - Farmschutz Entstehen und Dorf (Farmwesenwache, Dorfwache).
        //
        richteFarmwesenEin();
        // BAHN-D-R49: Anmeldung - ein Aufruf je Zeile - direkt UEBER dieser Zeile
        //
        // Bahn E - Farmschutz Pflanzen (Pflanzenwache).
        //
        richtePflanzenwacheEin();
        // BAHN-E-R49: Anmeldung - ein Aufruf je Zeile - direkt UEBER dieser Zeile
        //
        // Bahn F - Vanilla-Laufzeit (Bosse in der Gegnerwache, Drachenwache, Elitehaken).
        //
        richteVanillaEin();
        // BAHN-F-R49: Anmeldung - ein Aufruf je Zeile - direkt UEBER dieser Zeile
        //
        // Bahn G - Ueberfaelle (Ueberfallwache, Ueberfallseite).
        //
        richteUeberfallEin();
        // BAHN-G-R49: Anmeldung - ein Aufruf je Zeile - direkt UEBER dieser Zeile
        //
        // [R50 F50] Orts-Menues fuer Lotterie und Angelwettbewerb.
        //
        richteSpielseitenEin();
        // BAHN-F50: Anmeldung - ein Aufruf je Zeile - direkt UEBER dieser Zeile
    }

    /**
     * DAS NEULADEN DER RUNDE 49 - je Bahn ihre Zeilen UEBER ihrem Anker, etwa
     * {@code geaendert.addAll(uebernimmFarmschutz(datei));}. Was beim START gilt, liest
     * die Bahn in ihrer Anmeldung. Geruest: nichts geaendert.
     */
    private List<String> uebernimmRunde49(org.bukkit.configuration.ConfigurationSection datei) {
        List<String> geaendert = new java.util.ArrayList<>();
        //
        // Bahn A - Vanilla-Kern und Dateien (gegner.yml: Stufe vanilla, Takt, Toepfe, Titel).
        //
        // BAHN-A-R49: Leser beim Neuladen - direkt UEBER dieser Zeile
        //
        // Bahn B - Weltschutz (Weltwache, Hochwaldwache, Ortsfiguren, Spielregeln je Welt).
        //
        geaendert.addAll(uebernimmWeltschutz(datei));
        // BAHN-B-R49: Leser beim Neuladen - direkt UEBER dieser Zeile
        //
        // Bahn C - Farmschutz-Kern und Ertrag (die Fassade farmschutz, Verdienst, Blockbuch).
        //
        geaendert.addAll(uebernimmFarmschutz(datei, false));
        // BAHN-C-R49: Leser beim Neuladen - direkt UEBER dieser Zeile
        //
        // Bahn D - Farmschutz Entstehen und Dorf (Farmwesenwache, Dorfwache).
        //
        geaendert.addAll(uebernimmFarmwesen(datei, false));
        // BAHN-D-R49: Leser beim Neuladen - direkt UEBER dieser Zeile
        //
        // Bahn E - Farmschutz Pflanzen (Pflanzenwache).
        //
        geaendert.addAll(uebernimmPflanzenwerte(datei));
        // BAHN-E-R49: Leser beim Neuladen - direkt UEBER dieser Zeile
        //
        // Bahn F - Vanilla-Laufzeit (Bosse in der Gegnerwache, Drachenwache, Elitehaken).
        //
        // BAHN-F-R49: Leser beim Neuladen - direkt UEBER dieser Zeile
        //
        // Bahn G - Ueberfaelle (Ueberfallwache, Ueberfallseite).
        //
        // BAHN-G-R49: Leser beim Neuladen - direkt UEBER dieser Zeile
        //
        // Bahn H - Spielzeit-Sicherung (Zwischenstand der Spielzeit).
        //
        geaendert.addAll(uebernimmZwischenstand(datei)); // BAHN-H49
        // BAHN-H-R49: Leser beim Neuladen - direkt UEBER dieser Zeile
        return geaendert;
    }

    /**
     * DER BERICHT DER RUNDE 49 - beim Start ins Protokoll, beim Neuladen an den Rufer.
     * Je Bahn ihre Zeilen UEBER ihrem Anker (etwa "Farmschutz je Welt: ..." oder
     * "Drache: 1.300 je Woche"). Geruest: leer.
     */
    private List<String> berichtRunde49() {
        List<String> zeilen = new java.util.ArrayList<>();
        //
        // Bahn A - Vanilla-Kern und Dateien (gegner.yml: Stufe vanilla, Takt, Toepfe, Titel).
        //
        zeilen.addAll(berichtVanillaTermine());
        // BAHN-A-R49: Startbericht - direkt UEBER dieser Zeile
        //
        // Bahn B - Weltschutz (Weltwache, Hochwaldwache, Ortsfiguren, Spielregeln je Welt).
        //
        zeilen.addAll(Weltschutzliste.bericht(weltschutzwerte, weltschutzgeschrieben));
        // BAHN-B-R49: Startbericht - direkt UEBER dieser Zeile
        //
        // Bahn C - Farmschutz-Kern und Ertrag (die Fassade farmschutz, Verdienst, Blockbuch).
        //
        zeilen.addAll(farmschutz.bericht());
        // BAHN-C-R49: Startbericht - direkt UEBER dieser Zeile
        //
        // Bahn D - Farmschutz Entstehen und Dorf (Farmwesenwache, Dorfwache).
        //
        zeilen.add(Farmentstehliste.probe(farmentstehwerte));
        zeilen.add(Dorfliste.probe(dorfwerte));
        // BAHN-D-R49: Startbericht - direkt UEBER dieser Zeile
        //
        // Bahn E - Farmschutz Pflanzen (Pflanzenwache).
        //
        zeilen.addAll(berichtPflanzenwache());
        // BAHN-E-R49: Startbericht - direkt UEBER dieser Zeile
        //
        // Bahn F - Vanilla-Laufzeit (Bosse in der Gegnerwache, Drachenwache, Elitehaken).
        //
        zeilen.addAll(berichtVanilla());
        zeilen.addAll(berichtMonumente()); // [R49b F49c]
        // BAHN-F-R49: Startbericht - direkt UEBER dieser Zeile
        //
        // Bahn G - Ueberfaelle (Ueberfallwache, Ueberfallseite).
        //
        zeilen.addAll(berichtUeberfall());
        // BAHN-G-R49: Startbericht - direkt UEBER dieser Zeile
        //
        // Bahn H - Spielzeit-Sicherung (Zwischenstand der Spielzeit).
        //
        if (zwischenstandBericht != null) { // BAHN-H49
            zeilen.add(zwischenstandBericht);
        }
        // BAHN-H-R49: Startbericht - direkt UEBER dieser Zeile
        return zeilen;
    }

    /**
     * DAS BEENDEN DER RUNDE 49 - in onDisable mit den Bahnen, solange die Datenbank
     * steht. Je Bahn ihre Zeilen UEBER ihrem Anker (Laeufe stoppen, Stand abgeben).
     * Geruest: nichts.
     */
    private void beendeRunde49() {
        //
        // Bahn A - Vanilla-Kern und Dateien (gegner.yml: Stufe vanilla, Takt, Toepfe, Titel).
        //
        // BAHN-A-R49: Beenden - direkt UEBER dieser Zeile
        //
        // Bahn B - Weltschutz (Weltwache, Hochwaldwache, Ortsfiguren, Spielregeln je Welt).
        //
        // BAHN-B-R49: Beenden - direkt UEBER dieser Zeile
        //
        // Bahn C - Farmschutz-Kern und Ertrag (die Fassade farmschutz, Verdienst, Blockbuch).
        //
        farmschutz.vergiss();
        // BAHN-C-R49: Beenden - direkt UEBER dieser Zeile
        //
        // Bahn D - Farmschutz Entstehen und Dorf (Farmwesenwache, Dorfwache).
        //
        Werkstattwache.handelsXpSperre = null;
        Chunkgrenzwache.vollMelder = null;
        farmwesenwache = null;
        dorfwache = null;
        // BAHN-D-R49: Beenden - direkt UEBER dieser Zeile
        //
        // Bahn E - Farmschutz Pflanzen (Pflanzenwache).
        //
        pflanzenwache = null;
        // BAHN-E-R49: Beenden - direkt UEBER dieser Zeile
        //
        // Bahn F - Vanilla-Laufzeit (Bosse in der Gegnerwache, Drachenwache, Elitehaken).
        //
        if (drachenwache != null) {
            drachenwache.beende();
        }
        drachenwache = null;
        elitehaken = Elitehaken.KEINER;
        // BAHN-F-R49: Beenden - direkt UEBER dieser Zeile
        //
        // Bahn G - Ueberfaelle (Ueberfallwache, Ueberfallseite).
        //
        Ueberfallwache uw = ueberfallwache;
        if (uw != null) {
            uw.vergiss();
        }
        ueberfallwache = null;
        ueberfallseite = null;
        // BAHN-G-R49: Beenden - direkt UEBER dieser Zeile
        //
        // Bahn H - Spielzeit-Sicherung (Zwischenstand der Spielzeit).
        //
        beendeZwischenstand(); // BAHN-H49
        // BAHN-H-R49: Beenden - direkt UEBER dieser Zeile
    }

    // RUNDE 49 - die eigenen Methoden der Bahnen, je Bahn UEBER ihrem Anker.
    //
    // Bahn A - Vanilla-Kern und Dateien (gegner.yml: Stufe vanilla, Takt, Toepfe, Titel).
    //
    /**
     * Die Startberichtzeilen der Termine [R49 A]: je Vanilla-Boss mit Termin (Drachenabend)
     * der naechste Termin in Ortszeit (zeit.zone) und sein Topf je Woche. Null-sicher: Lief
     * der Start nicht bis zu den Gegnern, gibt es keine Zeile.
     */
    private List<String> berichtVanillaTermine() {
        Gegnerwerk werk = gegnerwerk;
        if (werk == null || wirtschaft == null) {
            return List.of();
        }
        try {
            return de.freimarken.kern.Gegnerleser.terminzeilen(werk.werte(), uhr.instant(),
                    wirtschaft.werte().zeit().zone());
        } catch (RuntimeException stoerung) {
            return List.of("Gegner: Termine nicht lesbar (" + stoerung.getClass().getSimpleName()
                    + ").");
        }
    }

    // BAHN-A-R49: Methoden - direkt UEBER dieser Zeile
    //
    // Bahn B - Weltschutz (Weltwache, Hochwaldwache, Ortsfiguren, Spielregeln je Welt).
    //

    /**
     * DER WELTSCHUTZ [13.12.2026, R49 Bahn B] beim Start: weltschutz lesen und die
     * Spielregeln je Welt schreiben. Den Besitzschutz traegt die Weltwache (angemeldet neben
     * der Schutzwache); sie liest {@link #weltschutzwerte} und die Hochwaldwache erst im
     * Ereignis - beide stehen, wenn das erste Ereignis kommt.
     */
    private void richteWeltschutzEin() {
        Weltschutzliste.Ergebnis gelesen = Weltschutzliste.aus(getConfig(), angaben.keySet());
        gelesen.klagen().forEach(getLogger()::warning);
        weltschutzwerte = gelesen.werte();
        weltschutzgeschrieben = schreibeWeltspielregeln(gelesen.werte());
    }

    /** weltschutz beim Neuladen - der Besitzschutz wirkt sofort, Spielregeln neu geschrieben. */
    private List<String> uebernimmWeltschutz(
            org.bukkit.configuration.ConfigurationSection datei) {
        Weltschutzliste.Ergebnis neu = Weltschutzliste.aus(datei, angaben.keySet());
        List<String> zeilen = new java.util.ArrayList<>(neu.klagen());
        Weltschutzliste.Werte alt = weltschutzwerte;
        zeilen.addAll(Weltschutzliste.neuladezeilen(alt, neu.werte()));
        weltschutzwerte = neu.werte();
        if (!neu.werte().spielregeln().equals(alt.spielregeln())) {
            weltschutzgeschrieben = schreibeWeltspielregeln(neu.werte());
        }
        return zeilen;
    }

    /** Schreibt die Spielregeln je Welt - dieselbe Hand wie beim Stadtfrieden. */
    private List<String> schreibeWeltspielregeln(Weltschutzliste.Werte werte) {
        List<String> geschrieben = new java.util.ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> eintrag : werte.spielregeln().entrySet()) {
            World welt = welten.get(eintrag.getKey());
            if (welt == null) {
                getLogger().warning("[Weltschutz] Welt " + eintrag.getKey() + " ist nicht"
                        + " geladen - ihre Spielregeln schreibt erst der naechste Start.");
                continue;
            }
            geschrieben.add(eintrag.getKey() + " " + Stadtfrieden.setzeSpielregeln(welt,
                    eintrag.getValue(), getLogger()));
        }
        return List.copyOf(geschrieben);
    }

    /**
     * Der Besitzschutz der Weltwache: die Regeln aus {@link #weltschutzwerte}, und als
     * Besitz ausserhalb der Bauwelten die Hochwald-Sicherungen. Beides gelesen im Ereignis:
     * Die Weltwache entsteht im Start VOR der Hochwaldwache.
     */
    private Weltwache.Besitzschutz besitzschutz() {
        return new Weltwache.Besitzschutz() {
            @Override
            public Set<de.freimarken.kern.Weltregel> regeln() {
                return weltschutzwerte.besitz();
            }

            @Override
            public Zustaendigkeit ausserhalb(String weltschluessel) {
                Hochwaldwache wache = hochwaldwache;
                return wache != null && wache.weltschluessel().equals(weltschluessel)
                        ? wache.alsZustaendigkeit() : null;
            }

            @Override
            public Set<String> wesenFrei() {
                return weltschutzwerte.wesenFrei();
            }

            // Schuetze oder Fahrer: DIESELBE Kette wie beim Bauen (Ladenschutz, Haeuser,
            // Sicherung, Stadtfelder, Inseln, Wolken, Parzellen) - keine zweite Eigentumsfrage.
            @Override
            public boolean darfBauen(Player spieler, Location ort) {
                Schutzwache wache = schutzwache;
                return wache != null
                        && wache.darfHandeln(spieler, de.freimarken.kern.Tat.BAUEN, ort);
            }
        };
    }

    /**
     * Die Hochwald-Sicherung als Einheit - fuer die Ortsregel der Gegner (Gegnerort) und den
     * Besitzdienst. Leer ohne Hochwald; WIRFT, wenn das Buch nicht laden konnte (die Ortsregel
     * faengt und sagt NEIN).
     */
    private java.util.Optional<Einheit> sicherungAn(String weltschluessel, int x, int z) {
        Hochwaldwache wache = hochwaldwache;
        return wache == null ? java.util.Optional.empty()
                : wache.einheitAn(weltschluessel, x, z);
    }

    /**
     * FREMDER BESITZ IM UMKREIS [R49 Bahn B - die Naht fuer Bahn G, Ueberfaelle]: Liegt im
     * Quadrat {@code mitte +- radius} (x und z) eine Einheit - Parzelle, Grundstueck, Insel,
     * Wolke, Hochwald-Sicherung -, auf der dieser Spieler nicht Eigentuemer ist? Die EIGENE
     * Sicherung und die eigene Wolke sind nicht fremd; jede andere Einheit schon (die
     * strenge Richtung - Ueberfaelle gibt es nur in den Farmwelten). Eine ganz gebaute Welt,
     * eine Welt im Frieden und jede Stoerung heissen JA. Die Rechnung steht in
     * {@link de.freimarken.kern.Gegnerort#fremderBesitz}.
     */
    private boolean fremderBesitzImUmkreis(Location mitte, int radius, java.util.UUID spieler) {
        if (mitte == null || mitte.getWorld() == null) {
            return true;
        }
        World welt = mitte.getWorld();
        String schluessel = welt.key().asString();
        Zustaendigkeit wer = bauwelten.get(schluessel);
        Hochwaldwache wache = hochwaldwache;
        Stadtfrieden frieden = stadtfrieden;
        de.freimarken.kern.Gegnerort.Lage lage = new de.freimarken.kern.Gegnerort.Lage() {
            @Override
            public java.util.Optional<Einheit> einheit(int x, int z) {
                return wer == null ? sicherungAn(schluessel, x, z) : wer.fuer(schluessel, x, z);
            }

            @Override
            public boolean ganzGebaut() {
                return wer != null && wer.ganzGebaut();
            }

            @Override
            public boolean imFrieden() {
                return frieden != null && frieden.imFrieden(welt);
            }

            @Override
            public boolean istEigen(Einheit e, java.util.UUID wem, int x, int z) {
                if (Hochwaldwache.ART.equals(e.art())) {
                    return wache != null && wache.istEigen(wem, schluessel, x, z);
                }
                Wolkenbuch wb = wolkenbuch;
                return "wolke".equals(e.art()) && wb != null
                        && wb.darfBauen(schluessel, wem, x, z);
            }

            @Override
            public boolean offenesMeer(int x, int z) {
                return false;
            }

            @Override
            public int abtastschritt() {
                return wer == null && wache != null
                        && wache.weltschluessel().equals(schluessel)
                        ? wache.feldgroesse() : de.freimarken.kern.Gegnerort.SCHRITT;
            }
        };
        return de.freimarken.kern.Gegnerort.fremderBesitz(lage, mitte.getBlockX(),
                mitte.getBlockZ(), radius, spieler);
    }
    // BAHN-B-R49: Methoden - direkt UEBER dieser Zeile
    //
    // Bahn C - Farmschutz-Kern und Ertrag (die Fassade farmschutz, Verdienst, Blockbuch).
    //

    /**
     * DER FARMSCHUTZ [13.12.2026, R49 Bahn C]: liest {@code farmschutz:}, gibt der Fassade
     * Sprache, Takt und Uhr und meldet sie an - IMMER, auch wenn keine Regel gilt: Ein
     * Neuladen kann eine einschalten. Dazu bekommt das Blockbuch die Fassade (angehaltene
     * Kolben, Fluesse und Wesenbloecke schreiben keine Zeile). Der Lohn fragt das Urteil
     * ueber die Marke am Wesen und braucht keine Anbindung.
     */
    private void richteFarmschutzEin() {
        uebernimmFarmschutz(getConfig(), true);
        farmschutz.gibSprache(() -> sprache);
        farmschutz.gibTakt(() -> getServer().getCurrentTick());
        farmschutz.gibUhr(uhr::millis);
        getServer().getPluginManager().registerEvents(farmschutz, this);
        if (blockwache != null) {
            blockwache.gibFarmschutz(farmschutz);
        }
    }

    /**
     * Liest {@code farmschutz:} [R49 Bahn C] - beim Start und bei jedem Neuladen. Klagen
     * und Bericht ins Protokoll; beim Neuladen je geaendertem Teil eine Zeile und die
     * Klagen in die Antwort.
     */
    private List<String> uebernimmFarmschutz(
            org.bukkit.configuration.ConfigurationSection datei, boolean start) {
        de.freimarken.kern.Farmschutzleser.Ergebnis gelesen =
                Farmschutz.lies(datei, this::weltschluessel);
        gelesen.klagen().forEach(getLogger()::severe);
        gelesen.bericht().forEach(getLogger()::info);
        List<String> antwort = new java.util.ArrayList<>();
        if (!start) {
            List<String> neu = de.freimarken.kern.Farmschutzwerte.neuladezeilen(
                    farmschutz.werte(), gelesen.werte());
            neu.forEach(getLogger()::info);
            antwort.addAll(neu);
            antwort.addAll(gelesen.klagen());
        }
        farmschutz.setzeWerte(gelesen.werte());
        return antwort;
    }
    // BAHN-C-R49: Methoden - direkt UEBER dieser Zeile
    //
    // Bahn D - Farmschutz Entstehen und Dorf (Farmwesenwache, Dorfwache).
    //
    /**
     * DAS FARMSCHUTZ-ENTSTEHEN UND DAS DORF [13.12.2026, R49 Bahn D]: liest die Werte und
     * meldet die Farmwesenwache und die Dorfwache an. Beide fragen die Fassade
     * {@code farmschutz} (gilt, melde) und nie selbst, welche Regel wo gilt.
     */
    private void richteFarmwesenEin() {
        uebernimmFarmwesen(getConfig(), true);
        farmwesenwache = new Farmwesenwache(() -> farmentstehwerte, farmschutz::werte, farmschutz::gilt,
                farmschutz::melde, Ortsfiguren::istFigur, block -> {
                    Blockmarken gemerkt = marken;
                    return gemerkt != null && gemerkt.istMarkiert(new Blockort(
                            block.getWorld().key().asString(), block.getX(), block.getY(),
                            block.getZ()));
                }, () -> getServer().getWorlds(), System::currentTimeMillis);
        getServer().getPluginManager().registerEvents(farmwesenwache, this);
        dorfwache = new Dorfwache(() -> dorfwerte, farmschutz::gilt, farmschutz::melde,
                Ortsfiguren::istFigur);
        getServer().getPluginManager().registerEvents(dorfwache, this);
        // Zwei Hoerer, die es schon gibt, fragen uns - kein zweiter Hoerer am Handel und an
        // der Wesengrenze: die Erfahrung des Kaufs und die Meldung des Abbruchs.
        Werkstattwache.handelsXpSperre = dorfwache::sperrtHandelsXp;
        Chunkgrenzwache.vollMelder = farmschutz::melde;
    }

    /**
     * Liest {@code farmschutz.entstehen/spawner/waerter} und {@code
     * farmschutz.dorf} [R49 D] - beim Start und bei jedem Neuladen. Klagen und Bericht ins
     * Protokoll; beim Neuladen je geaendertem Wert eine Zeile in der Antwort, und die
     * stillen Spawner der geladenen Chunks sehen nach (Regel oder Vorrat koennen sich
     * geaendert haben).
     */
    private List<String> uebernimmFarmwesen(
            org.bukkit.configuration.ConfigurationSection datei, boolean start) {
        Farmentstehliste.Ergebnis entstehen = Farmentstehliste.ausKonfiguration(datei);
        Dorfliste.Ergebnis dorf = Dorfliste.ausKonfiguration(datei);
        entstehen.klagen().forEach(getLogger()::severe);
        dorf.klagen().forEach(getLogger()::severe);
        List<String> antwort = new java.util.ArrayList<>();
        if (!start) {
            List<String> neu = new java.util.ArrayList<>(
                    Farmentstehliste.neuladezeilen(farmentstehwerte, entstehen.werte()));
            neu.addAll(Dorfliste.neuladezeilen(dorfwerte, dorf.werte()));
            neu.forEach(getLogger()::info);
            antwort.addAll(neu);
            antwort.addAll(entstehen.klagen());
            antwort.addAll(dorf.klagen());
        }
        farmentstehwerte = entstehen.werte();
        dorfwerte = dorf.werte();
        Farmwesenwache wache = farmwesenwache;
        if (!start && wache != null) {
            wache.sieheGeladeneNach();
        }
        return antwort;
    }

    /**
     * Die geltenden Werte des Entstehens [R49 D] - fuer Bahn C: Die Fangbremse (dichte)
     * nimmt Farmgebiete aus ({@code farmschutz.werte().istServerSpawner(welt, x, y, z)});
     * die Gebiete stehen nur im Farmschutzleser. Nie {@code null}.
     */
    Farmentstehwerte farmentstehwerte() {
        return farmentstehwerte;
    }

    // BAHN-D-R49: Methoden - direkt UEBER dieser Zeile
    //
    // Bahn E - Farmschutz Pflanzen (Pflanzenwache).
    //
    /**
     * DIE PFLANZENWACHE [13.12.2026, R49 E]: liest {@code farmschutz.pflanzen} und meldet die
     * Wache an. Ob eine Regel in einer Welt gilt, fragt sie die Fassade {@code farmschutz}.
     */
    private void richtePflanzenwacheEin() {
        pflanzenwache = new Pflanzenwache(farmschutz, () -> sprache);
        Pflanzenwerte.Ergebnis gelesen = Pflanzenwerte.lies(
                pflanzenAbschnitt(getConfig()));
        List<String> klagen = new java.util.ArrayList<>(gelesen.klagen());
        pflanzenwache.setze(gelesen.werte(), klagen);
        klagen.forEach(getLogger()::severe);
        getServer().getPluginManager().registerEvents(pflanzenwache, this);
    }

    /** Neuladen: liest {@code farmschutz.pflanzen} neu und meldet, was sich geaendert hat. */
    private List<String> uebernimmPflanzenwerte(
            org.bukkit.configuration.ConfigurationSection datei) {
        List<String> antwort = new java.util.ArrayList<>();
        Pflanzenwache wache = pflanzenwache;
        if (wache == null) {
            return antwort;
        }
        Pflanzenwerte.Ergebnis gelesen = Pflanzenwerte.lies(pflanzenAbschnitt(datei));
        List<String> klagen = new java.util.ArrayList<>(gelesen.klagen());
        Pflanzenwerte alt = wache.stand().werte();
        wache.setze(gelesen.werte(), klagen);
        klagen.forEach(getLogger()::severe);
        if (!alt.equals(gelesen.werte())) {
            String zeile = "Farmschutz Pflanzen neu gelesen: " + wache.artenZahl()
                    + " Arten, Handspur " + gelesen.werte().handspurTicks() + " Ticks.";
            getLogger().info(zeile);
            antwort.add(zeile);
        }
        antwort.addAll(klagen);
        return antwort;
    }

    /** Die Berichtzeilen der Pflanzenwache fuer den Start und das Neuladen. */
    private List<String> berichtPflanzenwache() {
        Pflanzenwache wache = pflanzenwache;
        if (wache == null) {
            return List.of();
        }
        return List.of("Farmschutz Pflanzen: " + wache.artenZahl() + " geschuetzte Arten,"
                + " Handspur " + wache.stand().werte().handspurTicks() + " Ticks / "
                + wache.stand().werte().handspurHoehe() + " Bloecke, Bauhinweis alle "
                + wache.stand().werte().bauhinweisMinuten() + " Minuten.");
    }

    /** {@code farmschutz.pflanzen} als einfache Maps und Listen fuer den Kern - oder null. */
    static java.util.Map<String, Object> pflanzenAbschnitt(
            org.bukkit.configuration.ConfigurationSection datei) {
        if (datei == null) {
            return null;
        }
        // ERST DIE VORGABE DES JARS, darueber die Datei - Schluessel fuer Schluessel. Eine
        // config.yml von vor dem Farmschutz hat den Abschnitt nicht, und Bukkit gibt dafuer
        // einen LEEREN zurueck: Bis zum 27.12.2026 stand darum live bei jedem Start "0
        // geschuetzte Arten", und jede Kolbenfarm lief. Wer nichts schuetzen will, schreibt
        // arten: [] hin.
        java.util.Map<String, Object> raus = new java.util.LinkedHashMap<>();
        org.bukkit.configuration.Configuration vorgabe =
                datei instanceof org.bukkit.configuration.Configuration c ? c.getDefaults()
                        : null;
        if (vorgabe != null && vorgabe.isConfigurationSection(Pflanzenwerte.PFAD)) {
            raus.putAll(pflanzenAlsMap(vorgabe.getConfigurationSection(Pflanzenwerte.PFAD)));
        }
        if (datei.contains(Pflanzenwerte.PFAD, true)
                && datei.isConfigurationSection(Pflanzenwerte.PFAD)) {
            raus.putAll(pflanzenAlsMap(datei.getConfigurationSection(Pflanzenwerte.PFAD)));
        }
        return raus.isEmpty() ? null : raus;
    }

    private static java.util.Map<String, Object> pflanzenAlsMap(
            org.bukkit.configuration.ConfigurationSection s) {
        java.util.Map<String, Object> raus = new java.util.LinkedHashMap<>();
        for (String schluessel : s.getKeys(false)) {
            Object wert = s.get(schluessel);
            raus.put(schluessel, wert instanceof org.bukkit.configuration.ConfigurationSection
                    sub ? pflanzenAlsMap(sub) : wert);
        }
        return raus;
    }
    // BAHN-E-R49: Methoden - direkt UEBER dieser Zeile
    //
    // Bahn F - Vanilla-Laufzeit (Bosse in der Gegnerwache, Drachenwache, Elitehaken).
    //
    /**
     * [R49 F] Die Vanilla-Laufzeit: das Urteil des Farmschutzes (Elite-Beute) und die Zone
     * der Termine an die Gegnerwache, der Elite-Haken (fuer die Ueberfaelle), die
     * Drachenwache (Drachenabend, Ritual-Sperre, Sieg ueber DYING).
     */
    private void richteVanillaEin() {
        if (gegnerwache == null || gegnerwerk == null || gegnerwerk.buch() == null) {
            return;
        }
        gegnerwache.gibFarmschutz(farmschutz::erlaubt);
        gegnerwache.gibZone(() -> wirtschaft.werte().zeit().zone());
        // [F49 Behebung] Die Gegnerwache leert die Drops des Grossen Waechters und gibt die
        // Beute direkt - die Werkstatt-Sperre vorlagen-mobs gilt dort ebenso (nur beim Start).
        boolean vorlagenGesperrt = Werkstattwache.werteAus(getConfig()
                .getConfigurationSection("werkstatt"), new ArrayList<>())
                .sperrt(de.freimarken.kern.Werkstattregel.Weg.VORLAGEN_MOBS);
        gegnerwache.gibVorlagenSperre(stueck -> vorlagenGesperrt && stueck != null
                && de.freimarken.kern.Werkstattregel.istVerzierungsvorlage(
                        stueck.getType().getKey().getKey()));
        elitehaken = gegnerwache.elitehaken();
        drachenwache = new Drachenwache(gegnerwache, gegnerwerk::werte, gegnerwerk.buch(),
                gegnerwache::weltVon, uhr::instant, () -> wirtschaft.werte().zeit().zone(),
                getLogger());
        getServer().getPluginManager().registerEvents(drachenwache, this);
        drachenwache.starte(this);
        // [R49b F49b] Die Zeile in /termine und die Seite "Drachenabend" der Drachenwartin.
        Drachenwache dw = drachenwache;
        if (terminBefehle != null) {
            terminBefehle.gibDrachenabend(dw::terminZeile);
        }
        // [R50 B50] Die Chronikzeile "Erste Bezwingung des Enderdrachen" - geschrieben,
        // sobald der Sieg feststeht (die stuendliche Chronik kennt den Erstsieg nicht:
        // hasBeenPreviouslyKilled gibt es nur im Augenblick des Sieges). Im Hauptfaden wie
        // die Buchung des Sieges und der Chroniklauf: Nebenfaeden schreiben nicht ueber die
        // gemeinsame Verbindung (Datenbank.verbindung - dort nur die lesende). Ein INSERT
        // IGNORE, einmal je Erstdrache.
        Chronikablage erstChronik = chronikablage;
        if (erstChronik != null) {
            gegnerwache.gibErstbezwingung(zeile -> {
                try {
                    erstChronik.merke(zeile);
                    getLogger().info("Chronik: Erste Bezwingung des Enderdrachen ("
                            + zeile.spieler() + ").");
                } catch (RuntimeException fehler) {
                    getLogger().log(java.util.logging.Level.SEVERE, "Chronik: Erste"
                            + " Bezwingung des Enderdrachen nicht geschrieben ("
                            + fehler.getClass().getSimpleName() + ", Bezwinger "
                            + zeile.spieler() + ", Kampf " + zeile.bezug()
                            + ") - bitte von Hand.", fehler);
                }
            });
        }
        // [R50 B50] Nach dem Sieg im Fenster: "heute schon besiegt" statt "laeuft".
        if (terminBefehle != null) {
            terminBefehle.gibDrachenBesiegt(dw::heuteBesiegt);
            // [R52 B52] Gefallen, Topf verfallen: "heute vorbei" - dieselbe Lage wie die Wartin.
            terminBefehle.gibDrachenVorbei(dw::heuteVorbei);
        }
        if (ortsmenues == null || !ortsmenues.gibDrachenabendseite("drachenflug",
                new Drachenabendseite(dw::abendstand, () -> wirtschaft.werte().zeit().zone(),
                        sprache::betrag))) {
            getLogger().warning("Drachenabend: keine Drachenwartin (menue drachenflug) - die"
                    + " Seite Drachenabend fehlt.");
        }
    }

    /** [R49 F] Der Live-Zustand des Endes im Startbericht (V49 2) - null-sicher. */
    private java.util.List<String> berichtVanilla() {
        try {
            return drachenwache == null ? java.util.List.of() : drachenwache.bericht();
        } catch (RuntimeException fehler) {
            return java.util.List.of("Drachenabend: Zustand nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ")");
        }
    }

    /**
     * [R49b F49c] Die End-Portale (config.yml reisen.end-portale): welche Welten und Arten
     * Spieler durchlassen - NUR BEIM START gelesen, wie die Ankunftswelt. Unbekannte Namen:
     * eine Warnzeile, sie gelten nicht.
     */
    private void richteEndportaleEin(Portalwache portalwache) {
        Set<String> weltschluessel = new java.util.LinkedHashSet<>();
        for (String name : getConfig().getStringList("reisen.end-portale.welten")) {
            World w = welten.get(name.trim());
            if (w == null || w.getEnvironment() != World.Environment.THE_END) {
                // Nur ein Ende: In Bau-, Farm- und Netherwelten fuehrte ein Endportal
                // (Festung) ins Haupt-Ende des Servers - dort bleibt jedes Portal zu.
                getLogger().warning("config.yml reisen.end-portale.welten: " + name
                        + " ist kein geladenes Ende - dort bleiben die Portale zu.");
                continue;
            }
            weltschluessel.add(w.key().asString());
        }
        Set<String> arten = new java.util.LinkedHashSet<>();
        for (String art : getConfig().getStringList("reisen.end-portale.arten")) {
            String a = art.trim().toLowerCase(java.util.Locale.ROOT);
            if (Portalwache.ARTEN.contains(a)) {
                arten.add(a);
            } else {
                getLogger().warning("config.yml reisen.end-portale.arten: unbekannt " + art
                        + " - erlaubt: " + new java.util.TreeSet<>(Portalwache.ARTEN));
            }
        }
        portalwache.gibEndportale(weltschluessel, arten);
        if (!weltschluessel.isEmpty() && !arten.isEmpty()) {
            getLogger().info("End-Portale offen: " + arten + " in " + weltschluessel
                    + " (nur in Freimarken-Welten, nur innerhalb der Weltgrenze).");
        }
    }

    /**
     * [R49b F49c] Je Welt mit Monument-Auftritt (gegner.yml struktur): liegt das naechste
     * innerhalb der Weltgrenze (V49 1)? Einmal je Welt und Lauf, null-sicher.
     */
    private java.util.List<String> berichtMonumente() {
        if (gegnerwerk == null) {
            return java.util.List.of();
        }
        try {
            return monumentzeile.bericht(gegnerwerk.werte(), welten::get);
        } catch (RuntimeException fehler) {
            return java.util.List.of("Monument-Zeile nicht gefragt ("
                    + fehler.getClass().getSimpleName() + ")");
        }
    }

    /**
     * [R49b F49c] Eine Erstattung (Gegenstand -> Menge) ins Abholfach - fuer die
     * Wither-Erstattung nach einem Absturz (Gegnerwerk.baue). Wirft bei einer Stoerung.
     */
    private void legeGegnererstattung(java.util.UUID spieler, Map<String, Integer> stuecke) {
        Abholablage fach = abholablage;
        if (fach == null) {
            throw new IllegalStateException("kein Abholfach");
        }
        List<de.freimarken.kern.Abholgut> gut = new java.util.ArrayList<>();
        for (Map.Entry<String, Integer> e : stuecke.entrySet()) {
            org.bukkit.Material m = org.bukkit.Material.matchMaterial(e.getKey());
            if (m != null && e.getValue() != null && e.getValue() > 0) {
                org.bukkit.inventory.ItemStack s = new org.bukkit.inventory.ItemStack(m,
                        e.getValue());
                gut.add(new de.freimarken.kern.Abholgut(Ladenware.beschriftung(s),
                        Ladenware.alsText(s)));
            }
        }
        fach.lege(spieler, "gegner", uhr.instant(), gut);
    }

    // BAHN-F-R49: Methoden - direkt UEBER dieser Zeile
    //
    // Bahn G - Ueberfaelle (Ueberfallwache, Ueberfallseite).
    //
    /**
     * DIE UEBERFAELLE [13.12.2026, R49 G] beim Start: die Ueberfallwache anmelden (auch ohne
     * Datenbank - Ort, Flasche und Blockriegel gelten dann, gewertet wird nicht) und die
     * Seite "Ueberfaelle" an die Jaeger-Figur (menue: lockmittel) haengen. Die Werte liest
     * sie bei jedem Ereignis aus gegner.yml (Neuladen ohne eigene Zeile).
     */
    private void richteUeberfallEin() {
        Gegnerwerk werk = gegnerwerk;
        if (werk == null) {
            getLogger().warning("Ueberfaelle: ohne gegner.yml keine Ueberfallwache - Raids"
                    + " bleiben Vanilla.");
            return;
        }
        Map<String, String> namen = new java.util.HashMap<>();
        for (String name : angaben.keySet()) {
            namen.put(weltschluessel(name), name);
        }
        Ueberfallwache.Welten welten = new Ueberfallwache.Welten() {
            @Override
            public String name(World welt) {
                return welt == null ? null : namen.get(welt.key().asString());
            }

            @Override
            public String anzeige(String welt) {
                Weltangabe angabe = angaben.get(welt);
                return angabe == null || angabe.anzeigename() == null
                        || angabe.anzeigename().isBlank() ? welt : angabe.anzeigename();
            }

            @Override
            public boolean fremderBesitz(Location mitte, int radius, java.util.UUID spieler) {
                return fremderBesitzImUmkreis(mitte, radius, spieler);
            }

            @Override
            public List<Ueberfallwache.Raidstand> raids() {
                // [R50 A50] Alle laufenden Raids der Freimarken-Welten - auch mit entladener Mitte
                // (getRaids() liefert die ganze Raid-Karte der Welt, nicht nur die geladenen).
                long nun = uhr.instant().toEpochMilli();
                List<Ueberfallwache.Raidstand> alle = new ArrayList<>();
                for (World w : getServer().getWorlds()) {
                    if (namen.get(w.key().asString()) == null) {
                        continue;
                    }
                    alle.addAll(Ueberfallwache.raidstaende(w.getRaids(),
                            m -> w.isChunkLoaded(m.getBlockX() >> 4, m.getBlockZ() >> 4), nun));
                }
                return alle;
            }

            @Override
            public java.util.Collection<? extends Player> nahe(Location mitte, int radius) {
                if (mitte == null || mitte.getWorld() == null) {
                    return List.of();
                }
                double r2 = (double) radius * radius;
                return mitte.getWorld().getPlayers().stream()
                        .filter(p -> p.getLocation().distanceSquared(mitte) <= r2).toList();
            }

            @Override
            public Player spieler(java.util.UUID kennung) {
                return kennung == null ? null : getServer().getPlayer(kennung);
            }
        };
        java.util.function.Supplier<java.time.ZoneId> zone = () -> wirtschaft == null
                ? java.time.ZoneId.of("Europe/Berlin") : wirtschaft.werte().zeit().zone();
        Ueberfallwache.Planer planer = new Ueberfallwache.Planer() {
            @Override
            public void nebenher(Runnable tat) {
                getServer().getScheduler().runTaskAsynchronously(FreimarkenPlugin.this, tat);
            }

            @Override
            public void danach(Runnable tat) {
                // [R49b G49b] Ein spaeter Rueckruf nach dem Abschalten ist kein Fehler.
                if (isEnabled()) {
                    getServer().getScheduler().runTask(FreimarkenPlugin.this, tat);
                }
            }
        };
        Ueberfallwache ueberfallwache = new Ueberfallwache(werk::werte, werk::buch, () -> sprache,
                () -> elitehaken, () -> gegnerwache == null ? null : gegnerwache.anbindung(),
                welten, new Ueberfallwache.Bukkithand(
                        () -> gegnerwache == null ? null : gegnerwache.anbindung(),
                        getLogger()),
                planer, uhr::instant, zone, uhr::millis, getLogger());
        getServer().getPluginManager().registerEvents(ueberfallwache, this);
        this.ueberfallwache = ueberfallwache;
        Ueberfallseite seite = new Ueberfallseite(werk::werte, werk::buch, welten,
                ueberfallwache::laeuftIn, ueberfallwache::zahl, planer, uhr::instant, zone,
                getLogger());
        this.ueberfallseite = seite;
        if (ortsmenues == null || !ortsmenues.gibUeberfallseite("lockmittel", seite)) {
            getLogger().warning("Ueberfaelle: kein Lockmittel-Haendler im Ortsmenue - die"
                    + " Seite Ueberfaelle fehlt.");
        }
    }

    /** Die Startberichtzeile der Ueberfaelle [R49 G] - null-sicher. */
    private List<String> berichtUeberfall() {
        Ueberfallwache uw = ueberfallwache;
        if (uw == null) {
            return List.of("Ueberfaelle: keine Ueberfallwache - Raids bleiben Vanilla.");
        }
        return List.of("Ueberfaelle: Wache an, gewertet laufen " + uw.gewertet()
                + "; Hauptleute ueber den Elitehaken"
                + (elitehaken == Elitehaken.KEINER ? " (noch keiner gesetzt)" : "") + ".");
    }

    // BAHN-G-R49: Methoden - direkt UEBER dieser Zeile

    /**
     * [R50 F50] DIE ORTS-MENUES DER SPIELE: {@code menue: lotterie} und {@code menue:
     * wettbewerb} (Figuren in data/altfurt/config-altfurt.yml) und der Knopf "Lotterie" auf der
     * Liste des Kontorschreibers ({@code menue: auftragsbrett}). Die Knoepfe tippen
     * {@code lotterie ziehen} und {@code wettbewerb anmelden} - die Befehle bleiben der einzige Weg.
     */
    private void richteSpielseitenEin() {
        if (ortsmenues == null) {
            getLogger().warning("Spielseiten: kein Ortsmenue - Lotterie und Angelwettbewerb"
                    + " bleiben ohne Menue.");
            return;
        }
        Lotterieseite lotterie = new Lotterieseite(() -> lotteriebuch, uhr::instant,
                sprache::betrag);
        ortsmenues.melde("lotterie", (wer, figur, seite) ->
                lotterie.seite(wer.getUniqueId(), false), LotterieBefehle.RECHT);
        if (!ortsmenues.gibLotterieseite("auftragsbrett", lotterie)) {
            getLogger().warning("Spielseiten: kein Kontorschreiber (menue auftragsbrett) -"
                    + " der Knopf Lotterie fehlt.");
        }
        WettbewerbBefehle wb = wettbewerbBefehle;
        if (wb == null) {
            getLogger().warning("Spielseiten: kein /wettbewerb - die Seite Angelwettbewerb"
                    + " fehlt.");
            return;
        }
        Wettbewerbsseite angeln = new Wettbewerbsseite(() -> wettbewerbsbuch, uhr::instant,
                sprache::betrag, wb::naechsterBeginn, wb::uhrzeit, Spielername::von);
        ortsmenues.melde("wettbewerb", (wer, figur, seite) -> angeln.seite(wer.getUniqueId()),
                WettbewerbBefehle.RECHT);
    }
    // BAHN-F50: Methoden - direkt UEBER dieser Zeile
    //
    // Bahn H - Spielzeit-Sicherung (Zwischenstand der Spielzeit).
    //
    // BAHN-H49-METHODEN (Spielzeit-Zwischenstand) ----------------------------------------

    /**
     * DER SPIELZEIT-ZWISCHENSTAND [13.12.2026, H49] - an der Spielzeitwache, VOR ihrem
     * starte(): liest {@code zeit.zwischenstand-minuten}, baut den eigenen Faden mit der
     * eigenen Spielzeitverbindung, gibt ihn dem Buch und teilt den Takt, wenn er laenger ist
     * als der Abstand. Ohne Datenbank gibt es nichts zu sichern - die Spielzeit lebt dann
     * ohnehin nur im Arbeitsspeicher.
     */
    private void richteZwischenstandEin(Spielzeitbuch buch) {
        Zwischenstand.Ergebnis gelesen = Zwischenstand.ausKonfiguration(getConfig());
        gelesen.klagen().forEach(getLogger()::warning);
        gelesen.bericht().forEach(getLogger()::warning);
        zwischenstandMinuten = gelesen.minuten();
        long takt = wirtschaft.werte().zeit().taktSekunden();
        if (zwischenstandMinuten == 0L) {
            zwischenstandBericht = "Spielzeit-Zwischenstand: aus (" + Zwischenstand.PFAD
                    + ": 0) - ein Absturz kostet bis zu einem Takt von " + takt
                    + " s je Spieler, in der Sperre nach einem Fehlschlag mehr.";
            return;
        }
        if (datenbank == null || !(spielzeit instanceof MariaSpielzeit)) {
            zwischenstandBericht = "Spielzeit-Zwischenstand: ohne Datenbank nicht noetig -"
                    + " die Spielzeit steht dann nur im Arbeitsspeicher.";
            return;
        }
        spielzeitnebenzug = new Spielzeitnebenzug(MariaSpielzeit.nebenfaden(datenbank),
                getLogger());
        buch.gibNebenzug(spielzeitnebenzug,
                Zwischenstand.schlaegeJeZug(takt, zwischenstandMinuten));
        int teile = Zwischenstand.teileJeTakt(takt, zwischenstandMinuten);
        spielzeitwache.teileTakt(teile);
        zwischenstandBericht = "Spielzeit-Zwischenstand: alle " + zwischenstandMinuten
                + " min ueber einen eigenen Faden - ein Absturz kostet hoechstens so viel je"
                + " Spieler" + (teile > 1 ? "; der Takt von " + takt + " s ist dafuer in "
                + teile + " Schlaege geteilt (derselbe Zeitgeber)." : ".");
    }

    /** Beim Neuladen [H49]: nur vergleichen - der Abstand gilt ab dem naechsten Start. */
    private List<String> uebernimmZwischenstand(
            org.bukkit.configuration.ConfigurationSection datei) {
        List<String> zeilen = new java.util.ArrayList<>();
        if (zwischenstandMinuten < 0L) {
            return zeilen;
        }
        Zwischenstand.Ergebnis gelesen = Zwischenstand.ausKonfiguration(datei);
        zeilen.addAll(gelesen.klagen());
        zeilen.addAll(gelesen.bericht());
        if (gelesen.minuten() != zwischenstandMinuten) {
            zeilen.add(Zwischenstand.PFAD + ": laeuft mit " + zwischenstandMinuten
                    + ", die Datei sagt " + gelesen.minuten() + " - NICHT uebernommen, gilt"
                    + " erst nach dem naechsten Start (der Zeitgeber steht).");
        }
        return zeilen;
    }

    /**
     * Im Abschalten [H49], VOR dem Spielzeittakt: keinen Zug mehr annehmen, begrenzt auf den
     * unterwegs warten, dann seine Verbindung schliessen. Den Rest schreibt danach
     * Spielzeitwache.beende() im Hauptfaden - oder laesst ihn, haengt der Zug noch, in der
     * Absturzsicherung.
     */
    private void beendeZwischenstand() {
        if (spielzeitnebenzug == null) {
            return;
        }
        spielzeitnebenzug.beende(Spielzeitnebenzug.FRIST_BEIM_ABSCHALTEN);
        spielzeitnebenzug = null;
        if (datenbank != null) {
            datenbank.schliesseSpielzeitverbindung();
        }
    }
    // BAHN-H-R49: Methoden - direkt UEBER dieser Zeile
}
