package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Buchung;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Stadtname;
import de.freimarken.kern.Tat;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /freistadt} - die Liste der Staedte und das Gruenden einer eigenen.
 *
 * <p>Geschnitten wie {@link LadenBefehle}: kein Wort im Programm (alles ueber
 * {@link Freistadttext} und {@link FreistadtSatz}), keine Entscheidung im Programm (alles
 * im {@link Freistadtbuch}), und genau EINE private {@link #sende} Stelle, durch die
 * jeder Zweig hinausgeht.
 *
 * <p><b>Warum das Gruenden hier liegt und nicht unter {@code /warp}:</b> Es ist eine
 * Verwaltungshandlung ueber 400.000 Mark und kein Reiseweg. Der Weg IN eine Stadt heisst
 * dagegen {@code /warp freistadt <name>} - so steht es an vier Stellen im Quelltext und
 * in der ausgelieferten {@code config.yml}, und ein eigener Reisebefehl machte aus vier
 * Zusagen vier Luegen.
 *
 * <p><b>Zwei Stufen beim Gruenden</b>, wie bei {@code /laden mieten}: Erst sagt der
 * Befehl, was es kostet und was danach uebrig bleibt, dann gruendet
 * {@code bestaetigen}. Eine Stadt ist das teuerste, was ein Spieler kaufen kann; ein
 * Vertipper im Namen darf nicht 400.000 Mark kosten.
 */
final class FreistadtBefehle {

    /** Der Name des Befehls. */
    static final String ARGUMENT = "freistadt";

    /** Der Name des Arguments von {@code gruenden}. */
    static final String ARGUMENT_NAME = "name";

    /**
     * Der Name des Preisarguments von {@code grundstueck anbieten}.
     *
     * <p>Als {@code longArg(0L)} und nicht als Wort: Brigadier weist damit alles ab, was
     * keine Zahl ist, und zwar mit seiner eigenen Fehlermarkierung UNTER dem falschen
     * Zeichen - besser als jede Absage, die wir danach schreiben koennten. Die untere
     * Grenze 0 ist keine Spielregel, sondern dieselbe Zahl, die auch das Buch prueft:
     * Ein Grundstueck, fuer dessen Abnahme der Verkaeufer zahlt, waere eine Geldquelle.
     */
    static final String ARGUMENT_PREIS = "preis";

    /**
     * Das Recht fuer {@code /freistadt} - die Liste.
     *
     * <p>Vorgabe fuer alle, wie bei {@code /laden}: Die Liste ist eine Auskunft. Wer
     * wissen will, welche Staedte es gibt, soll das koennen, bevor er spart.
     */
    static final String RECHT = "freimarken.freistadt";

    /**
     * Das Recht, eine Stadt zu GRUENDEN - ein eigenes.
     *
     * <p>Dieselbe Entscheidung wie bei {@code freimarken.laden.mieten}: Die Liste ist
     * eine Auskunft, das Gruenden bewegt Geld. Vorgabe fuer alle, bis Schritt 12 den Rang
     * Buerger daran haengt - und zwar DARAN und nicht als zweite Pruefung daneben.
     */
    static final String RECHT_GRUENDEN = "freimarken.freistadt.gruenden";

    /**
     * Das Recht, Grundstuecke zuzuschneiden [Teil C2].
     *
     * <p>Ein DRITTES Recht und nicht {@link #RECHT_GRUENDEN}: Wer gruendet, bewegt
     * 400.000 Mark; wer zuschneidet, bewegt nichts und arbeitet nur auf seinem eigenen
     * Feld. Dass das Buch ohnehin pruefen muss, ob ihm die Stadt gehoert, macht das
     * Recht nicht ueberfluessig - es ist die Stelle, an der ein Betreiber den ganzen
     * Zweig abschalten kann, ohne die Staedte anzutasten.
     *
     * <p>Vorgabe fuer alle, wie die beiden anderen: Der eigentliche Riegel ist der
     * Besitz der Stadt.
     */
    static final String RECHT_GRUNDSTUECK = "freimarken.freistadt.grundstueck";

    /**
     * Das Recht, ein angebotenes Grundstueck zu KAUFEN [Teil C3].
     *
     * <p>Ein viertes Recht, und es trennt die andere Seite ab: {@link #RECHT_GRUNDSTUECK}
     * gehoert dem Stadtbesitzer, der sein Feld teilt und Preise setzt. Kaufen tut ein
     * ANDERER - jemand, der (noch) keine Stadt hat. Und das ist genau der Weg, auf dem
     * man STADTBUERGER wird.
     *
     * <p><b>BERICHTIGT [12.11.2026, Teil D5]</b>: Hier stand, Schritt 12 haenge daran
     * den Rang Buerger. Das war eine Zusage, die der Plan nicht gibt - Plan 2318 nennt
     * als Rangvorteil nur "Freistadt gruenden", nicht das Kaufen. Der Satz war in sich
     * gedreht: Er machte den RANG Buerger zur Voraussetzung fuer den Weg, auf dem man
     * STADTBUERGER wird. Mit dem Gatter koennte ein Siedler kein Grundstueck kaufen, und
     * das verschenkte Grundstueck fuer angeworbene Buerger (Teil C3) haette keinen
     * Adressaten mehr: Wer vierzig Stunden gespielt hat, nimmt eher die gratis erste
     * Parzelle in der Markstadt.
     *
     * <p>Zwei Buerger, zwei Dinge: Der RANG kommt aus Spielzeit (Schritt 12), der
     * STADTBUERGER aus Grundbesitz (Teil D). Sie haben nichts miteinander zu tun, und
     * darum traegt das Neue ueberall seinen eigenen Namen.
     *
     * <p>Vorgabe fuer alle: Der eigentliche Riegel ist das Geld.
     */
    static final String RECHT_KAUFEN = "freimarken.freistadt.kaufen";

    /**
     * Darf ein Stadtbesitzer die Buergerrechte seiner Stadt einstellen.
     *
     * <p><b>Ein fuenftes Recht</b>, und es trennt eine neue Sache ab: Die drei bisherigen
     * gehen um Geld und um Flaechen, dieses um die REGELN eines Gebiets. Ein Betreiber,
     * der die Staedte ohne Buergerrechte laufen lassen will - alles bleibt beim
     * Stadtbesitzer -, nimmt es weg, und der ganze Zweig verschwindet; die Staedte
     * selbst bleiben unberuehrt.
     *
     * <p>Das ANZEIGEN haengt NICHT daran: Was in einer Stadt gilt, darf jeder lesen, der
     * dort steht. Ein Buerger muss wissen, was er darf, ohne den Besitzer zu fragen -
     * und ein Recht darauf waere eine Auskunft, die man sich verdienen muss.
     */
    static final String RECHT_RECHTE = "freimarken.freistadt.rechte";

    /**
     * Das Recht, Geld aus der Stadtkasse zu nehmen.
     *
     * <p>Ein FUENFTES Recht und nicht {@link #RECHT_RECHTE}: Wer Buergerrechte setzt,
     * aendert, was Fremde duerfen; wer abhebt, bewegt Geld. Ein Betreiber, der das eine
     * erlaubt und das andere nicht, soll das koennen - und mit einem gemeinsamen Recht
     * waere jede Einschraenkung eine doppelte.
     *
     * <p>Das ANSEHEN der Kasse haengt an keinem eigenen Recht: Wer in einer Stadt
     * steht, darf lesen, was sie einnimmt - dieselbe Entscheidung wie bei
     * {@code stadtbuerger} und {@code rechte}. Was eine Freistadt einnimmt, ist in
     * einer Freistadt keine Privatsache.
     */
    static final String RECHT_KASSE = "freimarken.freistadt.kasse";

    /**
     * Wer seine eigene Stadt AUFGEBEN darf [Teil E6].
     *
     * <p>Ein eigenes Recht und nicht {@link #RECHT_GRUENDEN}: Ein Betreiber kann das
     * Gruenden offen lassen und das Aufgeben schliessen - etwa auf einem Server, der
     * Staedte nur vom Team beenden lassen will. Dass es dafuer ohnehin
     * {@link #RECHT_RAEUMEN} gibt, macht die Trennung nicht ueberfluessig, sondern
     * sinnvoll.
     */
    static final String RECHT_AUFGEBEN = "freimarken.freistadt.aufgeben";

    /**
     * Wer FREMDE Staedte raeumen darf - das Team [Teil E6].
     *
     * <p>Das einzige Recht dieses Befehls, das ueber eigenen Besitz hinausgeht, und
     * darum ab Werk NUR fuer Operatoren. Wer es hat, loescht eine Stadt, fuer die ein
     * anderer 400.000 Mark gezahlt hat - die Erstattung geht darum an DESSEN Konto und
     * nicht an das eigene.
     */
    static final String RECHT_RAEUMEN = "freimarken.freistadt.raeumen";

    /** Wie viele Buchungen die Kasse hoechstens zeigt. */
    private static final int KASSE_ZEILEN = 10;

    /** Das Argument des Abhebebetrages. */
    private static final String ARGUMENT_BETRAG = "betrag";

    /** Das Argument des Regeltextes - der ganze Rest der Zeile. */
    private static final String ARGUMENT_TEXT = "text";

    /**
     * Das Recht, die Regeln der eigenen Stadt zu setzen.
     *
     * <p>Zu {@link #RECHT_RECHTE} und nicht zu {@link #RECHT_KASSE}: Beides sind
     * Regeln eines Gebiets, keine Geldbewegung. Ein siebtes Recht fuer denselben
     * Gedanken waere eine Einstellung, die niemand einzeln braucht.
     *
     * <p>Das ANSEHEN haengt an keinem Recht: Die Regeln einer Stadt liest jeder, der
     * dort steht - das ist ihr ganzer Zweck.
     */
    static final String RECHT_REGELN = RECHT_RECHTE;

    /** Das Argument des Rechtezweigs - der Name eines Buergerrechts. */
    private static final String ARGUMENT_RECHT = "recht";

    /**
     * Die Vorsilbe der Obergrenze: {@code freimarken.freistaedte.2} erlaubt zwei Staedte.
     *
     * <p><b>Seit Schritt 12 Teil H</b> [20.11.2026]: Bis dahin nahm der Riegel allein die
     * Zahl aus der {@code config.yml} - waehrend die Absage dem Spieler schon sagte "so
     * viele, wie dein Rang erlaubt". Eine Zusage ohne Bau, und zwar eine, die niemandem
     * auffaellt: Solange jeder dieselbe Zahl hat, sieht die Absage richtig aus.
     */
    private static final String RECHT_ANZAHL = "freimarken.freistaedte.";

    /** Der Zuschlag - eine Mitgliedschaft legt etwas auf den Rang. */
    private static final String RECHT_EXTRA_ANZAHL = "freimarken.extra.freistaedte.";

    private final Freistadtbuch buch;
    private final Kasse kasse;
    private final Sprache sprache;
    private final String weltschluessel;
    private final IntSupplier hoechstzahl;

    /**
     * Die Werbezeile aus {@code hinweise.rang-werbung} - als ABFRAGE.
     *
     * <p>Aus demselben Grund wie die Hoechstzahl: Sie ist neuladbar, und beim Bauen
     * kopiert waere sie nach {@code /freimarken neuladen} die alte.
     */
    private final Supplier<String> rangWerbung;

    /**
     * Das Buch der Grundstuecke - {@code null}, solange es keine gibt.
     *
     * <p>Null-faehig wie das Freistadtbuch in {@link WarpBefehle}: Faellt die
     * Grundstuecksablage beim Start aus, soll {@code /freistadt} weiter die Liste zeigen
     * und gruenden lassen. Dann sagt der Grundstueckszweig, dass er nicht kann - statt
     * stumm nichts zu tun.
     */
    private final Grundstuecksbuch grundstuecksbuch;

    /** Die abgesteckten Ecken je Spieler - fluechtig, siehe {@link Absteckbuch}. */
    private final Absteckbuch absteckbuch;

    /**
     * Das Serverprotokoll.
     *
     * <p>Den verlorenen Erloes eines Grundstuecksverkaufs: Das Geld ist abgebucht, das
     * Grundstueck uebertragen, und die Gutschrift an den Verkaeufer ist gescheitert.
     * Dass das nur hier protokolliert wird und nicht im Kern, ist Absicht - WAS eine
     * verlorene Gutschrift bedeutet, entscheidet der Betreiber.
     *
     * <p>Den Schmuck einer beendeten Stadt, der sich nicht raeumen liess
     * [Plan 15 Zeile 18a]: Stadt und Geld sind da schon durch. Der Kern faengt den Fehler und
     * gibt ihn im {@link Freistadtbuch.Endeentscheid} heraus - geschrieben wird er hier.
     *
     * <p>Und jede Tat ueber Stadt und Geld, die nicht durchging: Der Spieler liest nur,
     * dass es nicht klappte - warum, steht hier mit dem Fehlertyp.
     */
    private final java.util.logging.Logger protokoll;

    /**
     * Die Zone, in der ein Spieler Zeitpunkte liest - fuer den Kassenverlauf.
     *
     * <p>Als LIEFERANT und nicht als Wert, wie die Hoechstzahl: Sie steht in
     * {@code zeit.zone} und ist neuladbar, also darf sie nicht beim Bauen eingefroren
     * werden. Und sie kommt von aussen und nicht aus der Systemzone - auf einem
     * Rechner, dessen Zone nicht die des Servers ist, waere das eine zweite Quelle.
     */
    private final Supplier<ZoneId> zone;

    /**
     * @param weltschluessel die Welt der Freistaedte, aus {@code freistaedte.welt}, schon
     *                       umgewandelt. Leer heisst: Die Welt fehlt, und dann sagt jeder
     *                       Zweig das - statt in einer namenlosen Welt zu gruenden
     * @param hoechstzahl    wie viele Staedte erlaubt sind - beim GEBRAUCH gefragt und
     *                       nicht kopiert, damit ein Neuladen die Zahl erreicht. Sie
     *                       steht in der Absage, und eine veraltete Zahl darin waere eine
     *                       Absage, die sich nicht nachrechnen laesst
     * @param zone           in welcher Zone der Spieler die Zeitpunkte des
     *                       Kassenverlaufs liest - aus {@code zeit.zone}
     */

    FreistadtBefehle(Freistadtbuch buch, Kasse kasse, Sprache sprache,
                     String weltschluessel, IntSupplier hoechstzahl,
                     Supplier<String> rangWerbung,
                     Grundstuecksbuch grundstuecksbuch, Absteckbuch absteckbuch,
                     Supplier<ZoneId> zone,
                     java.util.logging.Logger protokoll) {
        this.buch = buch;
        this.kasse = kasse;
        this.sprache = sprache;
        this.weltschluessel = weltschluessel == null ? "" : weltschluessel;
        this.hoechstzahl = hoechstzahl;
        this.rangWerbung = rangWerbung;
        this.grundstuecksbuch = grundstuecksbuch;
        this.absteckbuch = absteckbuch;
        this.zone = zone;
        this.protokoll = protokoll;
    }

    /** Der Ablauf fuers Umbenennen [J7] - ohne ihn sagt /freistadt umbenennen nichts. */
    private Umbenennbefehl umbenennen;

    /** Das Umbenennen hereingeben - einmal beim Start. */
    FreistadtBefehle mitUmbenennung(Umbenennbefehl ablauf) {
        this.umbenennen = ablauf;
        return this;
    }

    /**
     * Die Kistenshops [B41] - als Abfrage, das Feld des Plugins wird beim Aufruf gelesen.
     * Ohne sie (null) folgt beim Grundstueckskauf kein Shop.
     */
    private Supplier<de.freimarken.kern.Shopablage> shopablage = () -> null;

    /** Die Shopablage hereingeben - einmal beim Start [B41]. */
    FreistadtBefehle mitShopablage(Supplier<de.freimarken.kern.Shopablage> ablage) {
        this.shopablage = ablage == null ? () -> null : ablage;
        return this;
    }

    /**
     * Die Folge im Spiel [I42]: Schilder neu beschriften, Shops Dritter abbauen. Ohne sie
     * (NICHTS) folgt nur die Zeile in der Ablage.
     */
    private de.freimarken.kern.Shopumschreibung.Folge shopfolge =
            de.freimarken.kern.Shopumschreibung.Folge.NICHTS;

    /** Die Folge hereingeben - einmal beim Start [I42]. */
    FreistadtBefehle mitShopfolge(de.freimarken.kern.Shopumschreibung.Folge folge) {
        this.shopfolge = folge == null ? de.freimarken.kern.Shopumschreibung.Folge.NICHTS
                : folge;
        return this;
    }

    /**
     * Der Shop folgt dem gekauften Grundstueck [B41]: die Shops des Verkaeufers, deren
     * Schild UND Kiste auf diesem Grundstueck stehen, gehen an den Kaeufer
     * ({@link de.freimarken.kern.Shopumschreibung}).
     *
     * @return wie viele folgten; -1 bei einer Stoerung (der Kauf gilt trotzdem)
     */
    static int shopsFolgen(de.freimarken.kern.Shopablage shops, Grundstuecksbuch buch,
                           Grundstuecksbuch.Entscheid entscheid, UUID verkaeufer,
                           UUID kaeufer) {
        return shopsFolgen(shops, buch, entscheid, verkaeufer, kaeufer,
                de.freimarken.kern.Shopumschreibung.Folge.NICHTS);
    }

    /** Wie oben, mit der Folge im Spiel [I42]. */
    static int shopsFolgen(de.freimarken.kern.Shopablage shops, Grundstuecksbuch buch,
                           Grundstuecksbuch.Entscheid entscheid, UUID verkaeufer,
                           UUID kaeufer, de.freimarken.kern.Shopumschreibung.Folge folge) {
        try {
            return de.freimarken.kern.Shopumschreibung.nachGrundstueckskauf(shops, buch,
                    entscheid, verkaeufer, kaeufer, folge);
        } catch (RuntimeException beimUmschreiben) {
            return -1;
        }
    }

    /** Was nach einem Umbenennen die Karte neu zeichnet [J7-Rest] - sonst nichts. */
    private Runnable karteNeu = () -> { };

    /** Den Kartenlauf hereingeben - einmal beim Start; er liest sein Feld beim Aufruf. */
    FreistadtBefehle mitKarte(Runnable neu) {
        this.karteNeu = neu == null ? () -> { } : neu;
        return this;
    }

    /**
     * Was nach Gruenden und Aufgeben die Ratsherren neu stellt [09.12.2026, E13] - die
     * EINE Stelle {@code stadtfigurenNeu} im Plugin. Gerufen nur nach Erfolg oder
     * Ungewiss [E14]: Sie liest den Stand frisch, und ein Ungewiss bleibt so nie mit einer
     * falschen Figur stehen; eine Absage laesst die Figuren in Ruhe.
     */
    private Runnable stadtfigurenNeu = () -> { };

    /** Den Ratsherren-Lauf hereingeben - einmal beim Start [E13]. */
    FreistadtBefehle mitStadtfiguren(Runnable neu) {
        this.stadtfigurenNeu = neu == null ? () -> { } : neu;
        return this;
    }

    /**
     * Ob nach einer Gruendung die Ratsherren neu zu stellen sind [09.12.2026, E14, Pruefer-13
     * Befund 3]: nur nach einer geschriebenen Gruendung - und bei UNGEWISS, wo der Stand
     * frisch gelesen werden muss. Eine Absage aendert keine Stadt, also keine Figur.
     */
    static boolean figurenNachGruendung(Freistadtbuch.Bescheid bescheid) {
        return bescheid == Freistadtbuch.Bescheid.GEGRUENDET
                || bescheid == Freistadtbuch.Bescheid.UNGEWISS;
    }

    /** Ob nach einem Ende die Ratsherren neu zu stellen sind [E14]: BEENDET oder UNGEWISS. */
    static boolean figurenNachEnde(Freistadtbuch.Endebescheid bescheid) {
        return bescheid == Freistadtbuch.Endebescheid.BEENDET
                || bescheid == Freistadtbuch.Endebescheid.UNGEWISS;
    }

    /** Die Ratsherren neu stellen; ein Fehler dort laesst die Antwort an den Spieler stehen. */
    private void stadtfigurenNeu() {
        try {
            stadtfigurenNeu.run();
        } catch (RuntimeException fehler) {
            protokoll.warning("Freistaedte: die Ratsherren liessen sich nicht neu stellen ("
                    + fehler.getClass().getSimpleName() + ") - beim naechsten Start oder"
                    + " Neuladen stehen sie wieder richtig.");
        }
    }

    /**
     * Das Stadtmenue [09.12.2026, E12]: oeffnet es fuer den Spieler in der Stadt, in der er
     * steht - {@code false}, wenn er in keiner steht oder das Menue fehlt (dann die Liste).
     */
    private java.util.function.Predicate<Player> stadtmenue = wer -> false;

    /**
     * Das Stadtmenue hereingeben [E12] - einmal beim Anmelden. {@code merker} bekommt
     * DIESES Exemplar (die Nahten des Menues); das Anmelden kann mehrfach laufen, das Menue
     * liest darum immer das zuletzt gemerkte.
     */
    FreistadtBefehle mitStadtmenue(java.util.function.Consumer<FreistadtBefehle> merker,
                                   java.util.function.Predicate<Player> oeffner) {
        if (merker != null) {
            merker.accept(this);
        }
        this.stadtmenue = oeffner == null ? wer -> false : oeffner;
        return this;
    }

    /**
     * Der nackte Befehl [E12]: in einer Stadt ihr Menue, sonst (und an der Konsole) die
     * Liste wie bisher. {@code /freistadt liste} zeigt immer die Liste.
     */
    int wurzel(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler != null && stadtmenue.test(spieler)) {
            return Command.SINGLE_SUCCESS;
        }
        return zeigeListe(zusammenhang);
    }

    /** Die Weltkennung der Freistaedte - leer, wenn die Welt fehlt [E12, Stadtmenue]. */
    String weltschluessel() {
        return weltschluessel;
    }

    /** Das Buch der Freistaedte - fuer das Stadtmenue [E12]; null, wenn die Welt fehlt. */
    Freistadtbuch buch() {
        return buch;
    }

    /**
     * /freistadt umbenennen NAME [bestaetigen] - die Stadt, in der der Spieler steht, nur
     * der Besitzer. Bezahlt vom KONTO des Besitzers, nicht aus der Stadtkasse.
     */
    private int benenne(CommandContext<CommandSourceStack> zusammenhang, String roh,
                        boolean bestaetigt) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null || umbenennen == null) {
            return 0;
        }
        benenne(spieler, spieler.getLocation().getBlockX(), spieler.getLocation().getBlockZ(),
                roh, bestaetigt);
        return Command.SINGLE_SUCCESS;
    }

    /**
     * DIE NAHT des Umbenennens [E12] - Befehl und Stadtmenue: die Stadt am Block
     * {@code x/z}, nur der Besitzer; Preis, Rueckfrage und Antwort sendet der Ablauf.
     */
    void benenne(Player spieler, int x, int z, String roh, boolean bestaetigt) {
        if (umbenennen == null) {
            return;
        }
        if (buch == null || weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return;
        }
        java.util.Optional<de.freimarken.kern.Parzelle> stadt;
        try {
            stadt = buch.stadtAn(weltschluessel, x, z);
        } catch (RuntimeException fehler) {
            stadt = java.util.Optional.empty();
        }
        if (stadt.isEmpty() || !stadt.get().gehoert(spieler.getUniqueId())) {
            umbenennen.keinBesitz(spieler);
            return;
        }
        de.freimarken.kern.Parzelle meine = stadt.get();
        String welt = weltschluessel;
        umbenennen.fuehreAus(spieler, new de.freimarken.kern.Umbenennung.Ziel(
                        de.freimarken.kern.Umbenennung.Was.FREISTADT,
                        String.valueOf(meine.id()), meine.eigentuemer(), meine.name()),
                roh == null ? "" : roh, bestaetigt, "/" + ARGUMENT + " umbenennen",
                buch::nameReserviert, (alt, neu) -> buch.umbenennen(meine, alt, neu),
                neu -> {
                    buch.erneuereVerzeichnis(welt);
                    // Die Karte der Freistaedte traegt den Namen - gleich neu zeichnen,
                    // nicht erst im naechsten Takt.
                    karteNeu.run();
                });
    }

    LiteralCommandNode<CommandSourceStack> freistadt() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(this::wurzel)
                .then(Commands.literal("liste")
                        .executes(this::zeigeListe))
                .then(Commands.literal("gruenden")
                        .requires(quelle -> quelle.getSender()
                                .hasPermission(RECHT_GRUENDEN))
                        .then(Commands.argument(ARGUMENT_NAME, StringArgumentType.word())
                                // KEIN Vorschlagsgeber: Der Name ist frei erfunden. Ein
                                // Vorschlag waere hier eine Behauptung - und die
                                // vergebenen Namen vorzuschlagen hiesse, bei jedem
                                // Tastendruck in die Ablage zu sehen.
                                .executes(this::frageNach)
                                .then(Commands.literal("bestaetigen")
                                        .executes(this::gruende))))
                // DIE GRUNDSTUECKE [Teil C2]. Das Literal traegt ein eigenes
                // .executes, und das ist keine Bequemlichkeit: Ein passendes Literal
                // verdeckt in Brigadier jedes Geschwister vollstaendig
                // (CommandNode.getRelevantNodes) - ohne eigenes .executes endete
                // "/freistadt grundstueck" in Brigadiers englischem "Unknown or
                // incomplete command". Dieselbe Falle wie bei /warp freistadt.
                .then(Commands.literal("grundstueck")
                        .requires(quelle -> quelle.getSender()
                                .hasPermission(RECHT_GRUNDSTUECK))
                        .executes(this::zeigeGrundstuecke)
                        .then(Commands.literal("ecke")
                                .executes(this::steckeEcke))
                        .then(Commands.literal("anlegen")
                                .executes(this::schneideZu))
                        .then(Commands.literal("aufloesen")
                                .executes(this::loeseAuf))
                        // --- Teil C3 ---------------------------------------
                        .then(Commands.literal("anbieten")
                                .then(Commands.argument(ARGUMENT_PREIS,
                                                LongArgumentType.longArg(0L))
                                        .executes(this::biete)))
                        .then(Commands.literal("zurueckziehen")
                                .executes(this::zieheZurueck))
                        .then(Commands.literal("kaufen")
                                .requires(quelle -> quelle.getSender()
                                        .hasPermission(RECHT_KAUFEN))
                                .executes(this::kaufe)))
                // Die Angebote stehen NEBEN dem Grundstueckszweig und nicht darin: Sie
                // sind eine Auskunft fuer jeden, der etwas sucht - und dafuer soll
                // niemand das Recht brauchen, das dem Stadtbesitzer gehoert.
                .then(Commands.literal("angebote")
                        .executes(this::zeigeAngebote))
                // DIE BUERGERRECHTE [Teil D3]. Der Zweig steht NEBEN grundstueck und
                // nicht darin: Er geht nicht um eine Flaeche, sondern um die Regeln der
                // ganzen Stadt - und das ANZEIGEN soll jeder duerfen, der dort steht.
                //
                // Eigenes .executes am Literal, aus demselben Grund wie bei
                // grundstueck: Ein passendes Literal verdeckt in Brigadier jedes
                // Geschwister vollstaendig.
                //
                // "an <recht>" und nicht "<recht> an": So liegen die zwei Literale
                // unmittelbar unter rechte, und die Vorschlagsliste der drei Rechte
                // kommt erst, wenn die Richtung klar ist. Umgekehrt haette ein Spieler,
                // der "an" tippt, es als Wert des Rechte-Arguments gesetzt - und bekaeme
                // "an ist kein Buergerrecht".
                // DIE STADTBUERGERLISTE [Teil D5]. NEBEN rechte und nicht darin: Die
                // eine Liste sagt, WER hier wohnt, die andere, WAS sie duerfen - zwei
                // Fragen, und beide duerfen alle lesen, die in der Stadt stehen.
                .then(Commands.literal("stadtbuerger")
                        .executes(this::zeigeStadtbuerger))
                // DIE STADTKASSE [Teil E1]. Der nackte Zweig ZEIGT, und das darf jeder,
                // der in der Stadt steht; abheben darf nur der Besitzer, und das prueft
                // die Regel im Buch - nicht dieser Zweig, denn der Satz an einen
                // Fremden soll den Namen der Stadt nennen, und den kennt nur das Buch.
                // DIE REGELN [Teil E2]. Der nackte Zweig ZEIGT sie - das ist ihr
                // Zweck, und es darf jeder, der in der Stadt steht. Setzen darf nur
                // der Besitzer, und das prueft die Regel im Buch.
                // DAS STADTRECHT [Chat 27.11.2026]: "nur in der mall oder in der
                // eigenen stadt mit freihandels lizens / stadtrecht erlaubt
                // (kostet geld)". Gezahlt wird aus der STADTKASSE, einmal.
                //
                // Kein eigenes Recht am Zweig: Der Riegel ist der BESITZ der Stadt,
                // und den fragt kaufeStadtrecht selbst. Ein Recht hier waere ein
                // zweiter Ort fuer dieselbe Frage - und die Antwort "nicht deine
                // Stadt" ist die sprechendere.
                .then(Commands.literal("stadtrecht")
                        .executes(this::kaufeStadtrecht))
                // DIE AUSBAUSTUFEN [07.12.2026, C1]. Der nackte Zweig zeigt Stufe, naechste
                // Stufe und Preis; gekauft wird nur mit der STUFE dahinter - so kauft ein
                // doppeltes Bestaetigen nie zwei Stufen. Den Besitz prueft das Buch.
                .then(Commands.literal("ausbau")
                        .executes(zusammenhang -> baueAus(zusammenhang, 0))
                        .then(Commands.literal("bestaetigen")
                                .executes(zusammenhang -> baueAus(zusammenhang, 0))
                                .then(Commands.argument(ARGUMENT_STUFE,
                                                IntegerArgumentType.integer(1, 99))
                                        .executes(zusammenhang -> baueAus(zusammenhang,
                                                IntegerArgumentType.getInteger(zusammenhang,
                                                        ARGUMENT_STUFE))))))
                // DIE VERKAUFSGEBUEHR JE STADT [Nutzer 07.12.2026]. Der nackte Zweig zeigt
                // Satz und Bereich; die Zahl dahinter setzt ihn. Das Argument hat KEINE
                // Grenzen: Jede ganze Zahl ausserhalb des Bereichs (auch -1 und 101)
                // bekommt den deutschen Satz aus dem Buch, nicht Brigadiers englischen.
                // Den Besitz prueft das Buch.
                .then(Commands.literal("gebuehr")
                        .executes(zusammenhang -> setzeGebuehr(zusammenhang, null))
                        .then(Commands.argument(ARGUMENT_PROZENT,
                                        IntegerArgumentType.integer())
                                .executes(zusammenhang -> setzeGebuehr(zusammenhang,
                                        IntegerArgumentType.getInteger(zusammenhang,
                                                ARGUMENT_PROZENT)))))
                .then(Commands.literal("umbenennen")
                        .executes(z -> benenne(z, null, false))
                        .then(Commands.argument("neuer", StringArgumentType.word())
                                .executes(z -> benenne(z,
                                        StringArgumentType.getString(z, "neuer"), false))
                                .then(Commands.literal("bestaetigen")
                                        .executes(z -> benenne(z,
                                                StringArgumentType.getString(z, "neuer"),
                                                true)))))
                .then(Commands.literal("regeln")
                        .executes(this::zeigeRegeln)
                        .then(Commands.literal("loeschen")
                                .requires(quelle -> quelle.getSender()
                                        .hasPermission(RECHT_REGELN))
                                .executes(zusammenhang -> setzeRegeln(zusammenhang,
                                        null)))
                        .then(Commands.argument(ARGUMENT_TEXT,
                                        StringArgumentType.greedyString())
                                .requires(quelle -> quelle.getSender()
                                        .hasPermission(RECHT_REGELN))
                                .executes(zusammenhang -> setzeRegeln(zusammenhang,
                                        StringArgumentType.getString(zusammenhang,
                                                ARGUMENT_TEXT)))))
                .then(Commands.literal("kasse")
                        .executes(this::zeigeKasse)
                        .then(Commands.literal("abheben")
                                .requires(quelle -> quelle.getSender()
                                        .hasPermission(RECHT_KASSE))
                                // EIN EIGENES .executes am Literal, und es zeigt die
                                // Kasse: Ohne es faellt "abheben" ohne Zahl in
                                // Brigadiers englische Fehlermeldung [Lehre von Teil
                                // C3]. Und es zeigt die KASSE und nicht einen Hinweis -
                                // wer abheben will, braucht als erstes die Zahl, die
                                // darin liegt.
                                .executes(this::zeigeKasse)
                                .then(Commands.argument(ARGUMENT_BETRAG,
                                                LongArgumentType.longArg(1))
                                        .executes(this::hebeAb))))
                // DAS ENDE EINER STADT [Plan 16, Teil E6]. Beide Zweige tragen ein
                // eigenes .executes am Literal - ohne es endet "/freistadt aufgeben"
                // in Brigadiers englischem "Unknown or incomplete command", und das
                // ist die Lehre von Teil C3. Hier zeigt es die RUECKFRAGE: Wer eine
                // Stadt beendet, soll zuerst lesen, was er dafuer bekommt.
                .then(Commands.literal("aufgeben")
                        .requires(quelle -> quelle.getSender()
                                .hasPermission(RECHT_AUFGEBEN))
                        .executes(this::frageNachAufgabe)
                        .then(Commands.literal("bestaetigen")
                                .executes(this::gibAuf)))
                .then(Commands.literal("raeumen")
                        .requires(quelle -> quelle.getSender()
                                .hasPermission(RECHT_RAEUMEN))
                        // OHNE Namen zeigt es die Liste: Wer raeumen will, braucht
                        // zuerst die Namen - und die stehen schon in /freistadt.
                        .executes(this::zeigeListe)
                        .then(Commands.argument(ARGUMENT_NAME, StringArgumentType.word())
                                .executes(this::frageNachRaeumung)
                                .then(Commands.literal("bestaetigen")
                                        .executes(this::raeume))))
                .then(Commands.literal("rechte")
                        .executes(this::zeigeRechte)
                        .then(Commands.literal("an")
                                .requires(quelle -> quelle.getSender()
                                        .hasPermission(RECHT_RECHTE))
                                .then(Commands.argument(ARGUMENT_RECHT,
                                                StringArgumentType.word())
                                        .suggests(FreistadtBefehle::schlageRechteVor)
                                        .executes(zusammenhang ->
                                                setzeRecht(zusammenhang, true))))
                        .then(Commands.literal("aus")
                                .requires(quelle -> quelle.getSender()
                                        .hasPermission(RECHT_RECHTE))
                                .then(Commands.argument(ARGUMENT_RECHT,
                                                StringArgumentType.word())
                                        .suggests(FreistadtBefehle::schlageRechteVor)
                                        .executes(zusammenhang ->
                                                setzeRecht(zusammenhang, false)))))
                .build();
    }

    /**
     * Der nackte Befehl und {@code liste} tun DASSELBE.
     *
     * <p>Kein zweiter Weg zu einer zweiten Antwort - dieselbe Entscheidung wie bei
     * {@code /laden}. Der Zweitname steht da, damit ihn findet, wer ihn sucht.
     */
    private int zeigeListe(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        List<Parzelle> staedte;
        try {
            staedte = buch.staedte(weltschluessel);
        } catch (RuntimeException fehler) {
            // Hierher schicken die Saetze nach einem ungewissen Ausgang.
            protokoll.log(Level.WARNING, "Die Liste der Freistaedte liess sich nicht lesen - "
                    + typ(fehler), fehler);
            sende(spieler, sprache.bau(FreistadtSatz.GRUNDSTUECK_GESTOERT, 1L,
                    Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        sende(spieler, Freistadttext.listeZeilen(sprache, staedte, Spielername::von));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die erste Stufe: fragen, was es kostet.
     *
     * <p>Hier wird NICHTS geprueft, was das Buch prueft - kein zweiter Ort fuer die
     * Namensregel. Wer sich vertippt, liest die Absage erst nach {@code bestaetigen},
     * und das ist richtig: Eine Rueckfrage, die schon absagt, ist keine Rueckfrage.
     */
    private int frageNach(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        String getippt = StringArgumentType.getString(zusammenhang, ARGUMENT_NAME);
        sende(spieler, Freistadttext.frageZeilen(sprache, getippt, buch.preis(),
                kasse.guthaben(spieler.getUniqueId())));
        return Command.SINGLE_SUCCESS;
    }

    /** Die zweite Stufe: gruenden. Alles Weitere entscheidet das Buch. */
    private int gruende(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        String getippt = StringArgumentType.getString(zusammenhang, ARGUMENT_NAME);
        // DIE ZAHL DIESES SPIELERS und nicht die der Datei: Rangzahl nimmt die hoechste
        // aus Recht und Datei und legt den Zuschlag darauf. Die EINE Auswertestelle, aus
        // demselben Grund wie bei den Parzellen und den Inseln - zwei Abschriften waeren
        // zwei Orte, an denen der Zuschlag vergessen wird.
        int erlaubt = Rangzahl.ausRecht(spieler, RECHT_ANZAHL, RECHT_EXTRA_ANZAHL,
                hoechstzahl.getAsInt());
        Freistadtbuch.Entscheid entscheid =
                buch.gruende(weltschluessel, spieler.getUniqueId(), getippt, erlaubt);
        protokolliereGruendung(entscheid, getippt, spieler.getUniqueId());
        if (figurenNachGruendung(entscheid.bescheid())) {
            stadtfigurenNeu();
        }
        // Nur diese Absage nennt, was fehlt - und bei ihr ist nichts abgebucht.
        long guthaben = entscheid.bescheid() == Freistadtbuch.Bescheid.ZU_WENIG_MARK
                ? kasse.guthaben(spieler.getUniqueId()) : 0L;
        sende(spieler, Freistadttext.antwortZeilen(sprache, entscheid, getippt,
                erlaubt, guthaben, rangWerbung.get()));
        return Command.SINGLE_SUCCESS;
    }

    // ------------------------------------ Das Ende einer Stadt [Teil E6]

    /**
     * Die Rueckfrage: Was bekommst du, wenn du deine Stadt aufgibst?
     *
     * <p>Dieselbe Bauart wie beim Gruenden, und aus dem umgekehrten Grund: Dort kostet
     * ein Vertipper 400.000 Mark, hier kostet er eine Stadt. Was er zurueckbekommt,
     * steht in der Frage - sonst bestaetigt er eine Zahl, die er nicht kennt.
     */
    private int frageNachAufgabe(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        Optional<Parzelle> stadt;
        try {
            stadt = buch.stadtAn(weltschluessel, spieler.getLocation().getBlockX(),
                    spieler.getLocation().getBlockZ());
        } catch (RuntimeException fehler) {
            return rueckfrageGestoert(spieler, fehler, Optional.empty(), "");
        }
        if (stadt.isEmpty() || !stadt.get().gehoert(spieler.getUniqueId())) {
            // DIE ZWEI ABSAGEN GEHEN DURCH DENSELBEN WEG wie die Tat selbst: Sonst
            // laese ein Spieler bei der Rueckfrage etwas anderes als beim Bestaetigen.
            sende(spieler, Freistadttext.endeZeilen(sprache, new
                    Freistadtbuch.Endeentscheid(stadt.isEmpty()
                            ? Freistadtbuch.Endebescheid.KEINE_STADT
                            : Freistadtbuch.Endebescheid.FREMDE_STADT, stadt, 0L, 0L),
                    ""));
            return Command.SINGLE_SUCCESS;
        }
        // Auch die BETRAEGE im Fang: Der Kassenstand fragt die Datenbank.
        long erstattung;
        long kassenstand;
        List<de.freimarken.kern.Festbuch.Endfest> fest;
        try {
            // STADTSCHULD [07.12.2026]: Die Rueckfrage nennt die Sperre, nicht einen Betrag,
            // der nie ausgezahlt wuerde - ueber denselben Weg wie die Tat.
            if (buch.stadtGesperrt(stadt.get())) {
                sende(spieler, Freistadttext.endeZeilen(sprache, new Freistadtbuch.Endeentscheid(
                        Freistadtbuch.Endebescheid.STEUERSCHULD, stadt, 0L, 0L), ""));
                return Command.SINGLE_SUCCESS;
            }
            erstattung = buch.erstattungFuer(stadt.get());
            kassenstand = buch.kassenstand(stadt.get());
            fest = buch.festerstattungBeimEnde(stadt.get());
        } catch (RuntimeException fehler) {
            return rueckfrageGestoert(spieler, fehler, stadt, "");
        }
        sende(spieler, Freistadttext.aufgabeFrageZeilen(sprache, stadt.get(), erstattung,
                kassenstand, fest, zone.get()));
        return Command.SINGLE_SUCCESS;
    }

    /** Und die Tat selbst. */
    private int gibAuf(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        Freistadtbuch.Endeentscheid entscheid = buch.gibAuf(weltschluessel,
                spieler.getUniqueId(), spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ());
        protokolliereEnde(entscheid, "");
        if (figurenNachEnde(entscheid.bescheid())) {
            stadtfigurenNeu();
        }
        sende(spieler, Freistadttext.endeZeilen(sprache, entscheid, "",
                stehendeOrte(entscheid)));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Eine Rueckfrage, die nicht lesen konnte: derselbe Satz und dieselbe Protokollzeile wie
     * bei der Tat.
     *
     * @param stadt   die Stadt, wenn sie schon gefunden war - fuer Name und Kasse in der Zeile
     * @param getippt der Name, den das Team getippt hat; bei der Rueckfrage zum Aufgeben leer
     */
    private int rueckfrageGestoert(Player spieler, RuntimeException fehler,
            Optional<Parzelle> stadt, String getippt) {
        Freistadtbuch.Endeentscheid gestoert = Freistadtbuch.Endeentscheid.geworfen(
                Freistadtbuch.Endebescheid.GESTOERT, stadt, fehler);
        protokolliereEnde(gestoert, getippt);
        sende(spieler, Freistadttext.endeZeilen(sprache, gestoert, getippt));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Was vom Ende einer Stadt im Protokoll steht - beide Wege dorthin gehen hier durch.
     *
     * <p>Liess sich nur der Schmuck nicht raeumen, ist das eine Waise ohne Folgen fuer den
     * Spieler: Die Kasse kehrt nie wieder, und die Karte liest nur lebende Staedte.
     *
     * @param getippt der Name, den das Team getippt hat - fuer die Zeile, wenn die Stadt
     *                gar nicht erst gefunden wurde; beim Aufgeben leer
     */
    private void protokolliereEnde(Freistadtbuch.Endeentscheid entscheid, String getippt) {
        Optional<Parzelle> stadt = entscheid.stadt();
        String konto = stadt.map(eine -> String.valueOf(eine.kasse())).orElse("?");
        String wer = "Freistadt " + stadt.map(Parzelle::name)
                .orElse(getippt.isEmpty() ? "?" : getippt) + " (Kasse " + konto + ")";
        if (entscheid.bescheid() == Freistadtbuch.Endebescheid.BEENDET) {
            protokoll.info(wer + " ist beendet und ausgezahlt - Erstattung "
                    + entscheid.erstattung() + " Mark (FREISTADT_AUFGEGEBEN), Kassengeld "
                    + entscheid.kasse() + " Mark (STADTKASSE_AUSGEZAHLT) an den Besitzer "
                    + stadt.orElseThrow().eigentuemer() + ".");
        }
        entscheid.fehler().ifPresent(fehler -> {
            if (entscheid.bescheid() == Freistadtbuch.Endebescheid.UNGEWISS) {
                protokolliereUngewiss(wer, "ob sie beendet ist", "Steht in der Tabelle parzellen"
                        + " noch eine Zeile mit kasse = '" + konto + "', ist nichts geschehen;"
                        + " sonst ist sie beendet und ausgezahlt, und hoechstens ihr Schmuck"
                        + " liegt noch in kosmetik_besitz.", fehler);
            } else {
                protokolliereGestoert(wer + " ist nicht beendet", fehler);
            }
        });
        entscheid.schmuck().ifPresent(fehler -> protokoll.log(Level.WARNING, wer
                + " ist beendet, aber ihr Schmuck (Stadtbanner, Kartenfarbe) liess sich nicht"
                + " raeumen - " + typ(fehler) + " Von Hand zu raeumen in kosmetik_besitz mit"
                + " traeger = " + konto + ".", fehler));
    }

    private void protokolliereGruendung(Freistadtbuch.Entscheid entscheid, String getippt,
                                        UUID gruender) {
        entscheid.fehler().ifPresent(fehler -> {
            String wer = "Freistadt " + getippt + " (Gruender " + gruender + ")";
            if (entscheid.bescheid() == Freistadtbuch.Bescheid.UNGEWISS) {
                protokolliereUngewiss(wer, "ob sie gegruendet ist", "Steht in der Tabelle"
                        + " parzellen eine Zeile mit name = '" + Stadtname.genormt(getippt)
                        + "', ist sie gegruendet und bezahlt; sonst ist nichts geschehen.", fehler);
            } else {
                protokolliereGestoert(wer + " ist nicht gegruendet", fehler);
            }
        });
    }

    private void protokolliereKauf(Grundstuecksbuch.Entscheid entscheid, UUID kaeufer) {
        entscheid.fehler().ifPresent(fehler -> {
            String wer = "Grundstueckskauf von " + kaeufer + " fuer " + entscheid.preis() + " Mark";
            if (entscheid.bescheid() == Grundstuecksbuch.Bescheid.UNGEWISS) {
                protokolliereUngewiss(wer, "ob er gilt", "Steht in der Tabelle buchungen bei"
                        + " diesem Spieler die Zeile grundstueck_gekauft von diesem Zeitpunkt,"
                        + " gehoert ihm das Grundstueck und der Verkaeufer ist bezahlt; sonst ist"
                        + " nichts geschehen.", fehler);
            } else {
                protokolliereGestoert(wer + ": nicht gekauft", fehler);
            }
        });
    }

    private void protokolliereAbheben(Freistadtbuch.Kassenentscheid entscheid, long betrag) {
        entscheid.fehler().ifPresent(fehler -> {
            String konto = entscheid.stadt().map(eine -> String.valueOf(eine.kasse()))
                    .orElse("?");
            String wer = betrag + " Mark aus der Stadtkasse " + konto;
            if (entscheid.bescheid() == Freistadtbuch.Kassenbescheid.UNGEWISS) {
                protokolliereUngewiss(wer, "ob abgehoben wurde", "Steht in der Tabelle buchungen"
                        + " bei spieler = '" + konto + "' die Zeile stadtkasse_abgehoben von diesem"
                        + " Zeitpunkt, hat der Besitzer das Geld; sonst ist nichts geschehen.", fehler);
            } else {
                protokolliereGestoert(wer + ": nicht abgehoben", fehler);
            }
        });
    }

    /** Sicher nichts geschehen - eine Warnung. */
    private void protokolliereGestoert(String was, Throwable fehler) {
        protokoll.log(Level.WARNING, was + ", es ist nichts geschehen - " + typ(fehler), fehler);
    }

    /**
     * Niemand weiss, ob es durchging - die Zeile nennt die EINE Stelle, an der es steht.
     *
     * @param merkmal woran der Betreiber sieht, was gilt
     */
    private void protokolliereUngewiss(String wer, String ob, String merkmal,
                                       Throwable fehler) {
        protokoll.log(Level.SEVERE, wer + ": Ungewiss, " + ob + " - "
                + typ(Objects.requireNonNullElse(fehler.getCause(), fehler)) + " " + merkmal
                + " Von Hand ist nichts auszugleichen.", fehler);
    }

    /** Der Fehlertyp gehoert in die Zeile: Ein Programmfehler saehe sonst aus wie das Netz. */
    private static String typ(Throwable fehler) {
        return fehler.getClass().getSimpleName() + ": " + fehler.getMessage() + ".";
    }

    /** Die Rueckfrage des Teams - mit dem Namen, nicht am Standort. */
    private int frageNachRaeumung(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        String getippt = StringArgumentType.getString(zusammenhang, ARGUMENT_NAME);
        Optional<Parzelle> stadt;
        try {
            stadt = buch.staedte(weltschluessel).stream()
                    .filter(eine -> eine.name().equalsIgnoreCase(getippt))
                    .findFirst();
        } catch (RuntimeException fehler) {
            return rueckfrageGestoert(spieler, fehler, Optional.empty(), getippt);
        }
        if (stadt.isEmpty()) {
            sende(spieler, Freistadttext.endeZeilen(sprache, new
                    Freistadtbuch.Endeentscheid(Freistadtbuch.Endebescheid.KEINE_STADT,
                            Optional.empty(), 0L, 0L), getippt));
            return Command.SINGLE_SUCCESS;
        }
        // Die Betraege im Fang - wie bei der Rueckfrage zum Aufgeben.
        long erstattung;
        long kassenstand;
        List<de.freimarken.kern.Festbuch.Endfest> fest;
        try {
            erstattung = buch.erstattungFuer(stadt.get());
            kassenstand = buch.kassenstand(stadt.get());
            fest = buch.festerstattungBeimEnde(stadt.get());
        } catch (RuntimeException fehler) {
            return rueckfrageGestoert(spieler, fehler, stadt, getippt);
        }
        sende(spieler, Freistadttext.raeumungFrageZeilen(sprache, stadt.get(), erstattung,
                kassenstand, fest, zone.get()));
        return Command.SINGLE_SUCCESS;
    }

    /** Und die Raeumung selbst. */
    private int raeume(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        String getippt = StringArgumentType.getString(zusammenhang, ARGUMENT_NAME);
        Freistadtbuch.Endeentscheid entscheid = buch.raeume(weltschluessel, getippt);
        protokolliereEnde(entscheid, getippt);
        if (figurenNachEnde(entscheid.bescheid())) {
            stadtfigurenNeu();
        }
        sende(spieler, Freistadttext.endeZeilen(sprache, entscheid, getippt,
                stehendeOrte(entscheid)));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die Kistenshops, die ein gestoertes Ende aufhielten [B43 Nacharbeit] - fuer
     * aufgeben UND raeumen derselbe Weg; leer, wenn es nicht an ihnen lag.
     */
    private String stehendeOrte(Freistadtbuch.Endeentscheid entscheid) {
        if (entscheid.bescheid() != Freistadtbuch.Endebescheid.GESTOERT
                || entscheid.stadt().isEmpty()) {
            return "";
        }
        return Ladenshops.orte(buch.stehendeShops(entscheid.stadt().get()));
    }

    // ------------------------------------ Angebot und Verkauf [Teil C3]

    /** Das Grundstueck unter den Fuessen zum Verkauf stellen. */
    private int biete(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (grundstuecksbuch == null) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        long preis = LongArgumentType.getLong(zusammenhang, ARGUMENT_PREIS);
        antworteAufZuschnitt(spieler, grundstuecksbuch.biete(weltschluessel,
                spieler.getUniqueId(), spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ(), preis));
        return Command.SINGLE_SUCCESS;
    }

    /** Das Angebot zuruecknehmen. */
    private int zieheZurueck(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (grundstuecksbuch == null) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        antworteAufZuschnitt(spieler, grundstuecksbuch.biete(weltschluessel,
                spieler.getUniqueId(), spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ(),
                de.freimarken.kern.Grundstueck.KEIN_ANGEBOT));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Das angebotene Grundstueck unter den Fuessen kaufen - das Abnahmekriterium.
     *
     * <p><b>Beide Seiten erfahren es</b>, und der Verkaeufer nur, wenn er online ist:
     * Eine Nachricht an einen abgemeldeten Spieler gibt es in diesem Projekt nicht (das
     * Abholfach ist fuer WARE, nicht fuer Worte). Wer offline verkauft, sieht es in
     * {@code /mark verlauf} - und darum tragen die drei Buchungsgruende eigene Worte.
     */
    private int kaufe(CommandContext<CommandSourceStack> zusammenhang) {
        Player kaeufer = spielerAus(zusammenhang);
        if (kaeufer == null) {
            return 0;
        }
        if (grundstuecksbuch == null) {
            sende(kaeufer, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        // Der Eigentuemer VOR dem Kauf: Danach ist es der Kaeufer selbst, und dann
        // waere nicht mehr zu sagen, wem die Meldung gilt.
        var vorher = grundstuecksbuch.anStelle(weltschluessel,
                kaeufer.getLocation().getBlockX(), kaeufer.getLocation().getBlockZ());
        long guthaben = kasse.guthaben(kaeufer.getUniqueId());
        Grundstuecksbuch.Entscheid entscheid = grundstuecksbuch.kaufe(weltschluessel,
                kaeufer.getUniqueId(), kaeufer.getLocation().getBlockX(),
                kaeufer.getLocation().getBlockZ());
        protokolliereKauf(entscheid, kaeufer.getUniqueId());

        java.util.UUID verkaeufer = vorher.map(
                de.freimarken.kern.Grundstueck::eigentuemer).orElse(null);
        // DER SHOP FOLGT DEM GRUND [B41, Nutzerentscheid 12.12.2026]: nach dem Kauf, mit
        // eigenem Fang - der Kauf ist geschehen und bezahlt. Scheitert das Umschreiben,
        // bleibt der Shop beim Verkaeufer (kein Dupe), und das Protokoll sagt es.
        int gefolgt = 0;
        if (entscheid.bescheid() == Grundstuecksbuch.Bescheid.GEKAUFT) {
            gefolgt = shopsFolgen(shopablage.get(), grundstuecksbuch, entscheid,
                    verkaeufer, kaeufer.getUniqueId(), shopfolge);
            if (gefolgt != 0) {
                protokoll.info("Grundstueckskauf von " + kaeufer.getUniqueId()
                        + (gefolgt < 0 ? ": Kistenshops NICHT umgeschrieben (Stoerung) -"
                                + " sie gehoeren noch dem Verkaeufer " + verkaeufer
                                : ": Kistenshops gefolgt: " + gefolgt) + ".");
            }
        }
        sende(kaeufer, Freistadttext.kaufZeilen(sprache, entscheid,
                verkaeufer == null ? "?" : Spielername.von(verkaeufer), guthaben));
        // Was mit dem Grund an ihn fiel und dass dessen Ankauf ruht [Prueferbefund B41].
        sende(kaeufer, Freistadttext.shopsGefolgtZeilen(sprache, gefolgt));

        // NACH DEM BESCHEID gefragt und nicht nach erfolgreich(): Jenes Wort meint
        // ERTEILT, also den Zuschnitt - ein Kauf traegt GEKAUFT. Mit erfolgreich()
        // stand hier ein Zweig, der nie lief, und der Verkaeufer erfuhr nichts.
        if (entscheid.bescheid() == Grundstuecksbuch.Bescheid.GEKAUFT
                && verkaeufer != null) {
            // Ueber Bukkit und nicht ueber kaeufer.getServer(): Jeder andere Zweig
            // dieses Programms sucht so (AnfragenBefehle, BlockBefehle, ShopBefehle),
            // und nur FreimarkenPlugin fragt getServer - weil es selbst das Plugin
            // ist. Zwei Wege zu derselben Tat heisst hier auch: Der Spielerstellvertreter
            // der Proben kennt den zweiten nicht, und dieser Zweig war darum nicht
            // zu durchlaufen.
            Player derAndere = org.bukkit.Bukkit.getPlayer(verkaeufer);
            if (derAndere != null) {
                // Der Satz, mit dem GEBUCHT wurde - aus dem Entscheid, nicht neu
                // gerechnet: Ein Neuladen dazwischen liesse Betrag und Satz auseinander.
                sende(derAndere, Freistadttext.verkaufZeilen(sprache, entscheid,
                        kaeufer.getName(), entscheid.prozent()));
            }
        }
        // [N48] Die verlorene Auflage meldet Grundstuecksbuch.kaufe selbst ueber die
        // Wache des Freistadtbuchs - hier steht kein zweiter Weg dazu.
        return Command.SINGLE_SUCCESS;
    }

    /**
     * DER EINE SENDEWEG der Stadthinweise [13.12.2026, N48, Nutzerentscheid]: Verlor eine
     * Freistadt ihr letztes vergebenes Grundstueck (erkannt im Freistadtbuch, an EINER Stelle
     * fuer Rueckkauf und Aufloesen), liest der Besitzer es hier - sofort, wenn er online ist,
     * sonst beim naechsten Beitritt. Lesen, senden, DANACH vermerken; scheitert etwas, bleibt
     * der Hinweis ungelesen und kommt wieder. Der Beitritt haengt nie daran.
     *
     * <p>Gesendet wird der HEUTIGE Stand (Name, Mangel, was ruht). Ist die Stadt sicher weg,
     * gehoert sie einem anderen oder ist die Auflage wieder erfuellt (oder gattert nichts
     * mehr), wird der Hinweis ohne Senden erledigt - es gibt nichts mehr zu melden. Unklar
     * (kein Weltschluessel, keine einzige Stadt lesbar) bleibt er wartend, wie beim
     * Festhinweis [43c-n]. Je Stadt hoechstens EINE Meldung, auch bei mehreren Hinweisen.
     *
     * @return wie viele Meldungen hinausgingen
     */
    int liefereStadthinweise(Player wer) {
        if (wer == null) {
            return 0;
        }
        UUID kennung = wer.getUniqueId();
        try {
            List<de.freimarken.kern.Stadthinweis> warten = buch.stadthinweise(kennung);
            if (warten.isEmpty() || weltschluessel.isEmpty()) {
                return 0;
            }
            List<Parzelle> staedte = buch.staedte(weltschluessel);
            if (staedte.isEmpty()) {
                return 0;
            }
            Optional<Freistadtbuch.Gattert> gattert = buch.gattert();
            List<Component> zeilen = new java.util.ArrayList<>();
            List<Long> erledigt = new java.util.ArrayList<>();
            java.util.Set<Long> gemeldet = new java.util.HashSet<>();
            int meldungen = 0;
            for (de.freimarken.kern.Stadthinweis h : warten) {
                erledigt.add(h.id());
                Optional<Parzelle> stadt = staedte.stream()
                        .filter(s -> s.id() == h.stadt()).findFirst();
                if (stadt.isEmpty() || !stadt.get().gehoert(kennung) || gattert.isEmpty()
                        || !gemeldet.add(h.stadt())) {
                    continue;
                }
                Freistadtbuch.Auflage jetzt = buch.auflage(stadt.get());
                if (jetzt.erfuellt()) {
                    continue;
                }
                zeilen.addAll(Freistadttext.auflageVerlorenZeilen(sprache, stadt.get().name(),
                        jetzt, gattert.get()));
                meldungen++;
            }
            if (!zeilen.isEmpty()) {
                sende(wer, zeilen);
            }
            buch.vermerkeStadthinweise(kennung, erledigt);
            return meldungen;
        } catch (RuntimeException fehler) {
            protokoll.warning("Stadthinweis an " + kennung + " nicht zugestellt ("
                    + fehler.getClass().getSimpleName() + ") - er kommt beim naechsten"
                    + " Beitritt wieder.");
            return 0;
        }
    }

    /** Alle Angebote dieser Welt - ueber alle Staedte. */
    private int zeigeAngebote(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (grundstuecksbuch == null || weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        sende(spieler, Freistadttext.angeboteZeilen(sprache,
                grundstuecksbuch.angebote(weltschluessel), Spielername::von));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die EINE Antwort auf einen Entscheid, der kein Kauf ist.
     *
     * <p>Zuschneiden, Aufloesen, Anbieten und Zuruecknehmen gehen alle hier hindurch:
     * Vier Zweige mit vier eigenen Sendefolgen waeren vier Stellen, an denen das
     * Guthaben vergessen wird - und die Absage "zu wenig Mark" nennt daraus den
     * Fehlbetrag.
     */
    private void antworteAufZuschnitt(Player spieler,
                                      Grundstuecksbuch.Entscheid entscheid) {
        sende(spieler, Freistadttext.zuschnittZeilen(sprache, entscheid,
                grundstuecksbuch.hoechstzellen(),
                kasse.guthaben(spieler.getUniqueId())));
    }

    // ----------------------------------------- Die Grundstuecke [Teil C2]

    /**
     * Eine Ecke abstecken - an der Stelle, an der der Spieler steht.
     *
     * <p>Kein Werkzeug und kein Klick, sondern ein Befehl an der eigenen Stelle: Ein
     * Klickwerkzeug braeuchte ein eigenes Bukkit-Ereignis und einen Gegenstand, den
     * jemand verlieren kann. So steht der ganze Zweig in diesem Baum.
     *
     * <p>Geprueft wird hier NICHTS - nicht die Welt, nicht die Stadt, nicht das Feld.
     * Eine Ecke ist eine Marke und noch keine Handlung; wer sie an einer unmoeglichen
     * Stelle setzt, erfaehrt es beim Anlegen. Umgekehrt muesste dieser Zweig jede Regel
     * des Buchs ein zweites Mal kennen.
     */
    private int steckeEcke(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (grundstuecksbuch == null) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        Absteckbuch.Stand stand = absteckbuch.stecke(spieler.getUniqueId(),
                spieler.getLocation().getBlockX(), spieler.getLocation().getBlockZ());
        sende(spieler, Freistadttext.eckeZeilen(sprache, stand,
                grundstuecksbuch.plan()));
        return Command.SINGLE_SUCCESS;
    }

    /** Aus den zwei abgesteckten Ecken ein Grundstueck machen. */
    private int schneideZu(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (grundstuecksbuch == null) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        var fertige = absteckbuch.fertige(spieler.getUniqueId());
        if (fertige.isEmpty()) {
            sende(spieler, Freistadttext.fehlendeEckenZeilen(sprache,
                    absteckbuch.zahl(spieler.getUniqueId())));
            return Command.SINGLE_SUCCESS;
        }
        Grundstuecksbuch.Entscheid entscheid = grundstuecksbuch.schneideZu(
                weltschluessel, spieler.getUniqueId(), fertige.get().eine(),
                fertige.get().andere());
        if (entscheid.erfolgreich()) {
            // VERGESSEN nach dem Erfolg: Blieben die Ecken stehen, versuchte das
            // naechste anlegen dasselbe Grundstueck noch einmal - und die Absage
            // "hier liegt schon ein Grundstueck" waere die eigene.
            absteckbuch.vergiss(spieler.getUniqueId());
        }
        antworteAufZuschnitt(spieler, entscheid);
        return Command.SINGLE_SUCCESS;
    }

    /** Das Grundstueck aufloesen, auf dem der Spieler steht. */
    private int loeseAuf(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (grundstuecksbuch == null) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        Grundstuecksbuch.Entscheid entscheid = grundstuecksbuch.loeseAuf(weltschluessel,
                spieler.getUniqueId(), spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ());
        // Die Kistenshops, die das Aufloesen aufhielten [B43 Nacharbeit].
        String stehend = entscheid.bescheid() == Grundstuecksbuch.Bescheid.GESTOERT
                ? Ladenshops.orte(grundstuecksbuch.stehendeShops(weltschluessel,
                        spieler.getLocation().getBlockX(),
                        spieler.getLocation().getBlockZ()))
                : "";
        sende(spieler, Freistadttext.aufgeloestZeilen(sprache, entscheid,
                grundstuecksbuch.hoechstzellen(),
                kasse.guthaben(spieler.getUniqueId()), stehend));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die Grundstuecke der Stadt, in der der Spieler steht.
     *
     * <p>Die Stadt kommt aus dem ORT und nicht aus einem Namen: Wer zuschneidet, steht
     * in seiner Stadt - und ein Name waere ein zweiter Weg, dieselbe Stadt zu nennen.
     */
    private int zeigeGrundstuecke(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (grundstuecksbuch == null || weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        var stadt = buch.stadtAn(weltschluessel, spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ());
        if (stadt.isEmpty()) {
            antworteAufZuschnitt(spieler, new Grundstuecksbuch.Entscheid(
                    Grundstuecksbuch.Bescheid.KEINE_STADT, java.util.Optional.empty(),
                    0, 0L, 0L));
            return Command.SINGLE_SUCCESS;
        }
        sende(spieler, Freistadttext.grundstueckZeilen(sprache, stadt.get().name(),
                grundstuecksbuch.inStadt(stadt.get().id()), Spielername::von));
        return Command.SINGLE_SUCCESS;
    }

    // --- Teil D5: die Stadtbuergerliste ----------------------------------------

    /**
     * Zeigt, wer in dieser Stadt Buerger ist.
     *
     * <p>Ohne Rechtepruefung und ohne Besitzfrage, wie {@code zeigeRechte} und
     * {@code zeigeGrundstuecke}: Wer in einer Stadt steht, darf lesen, wer dort wohnt.
     *
     * <p><b>Die Liste wird GERECHNET und nicht gelesen</b>: Es gibt keine Tabelle
     * stadt_buerger. {@code inStadt} gibt die Grundstuecke, und
     * {@code Stadtbuergerschaft} macht daraus die Buerger - dieselbe Regel, nach der
     * auch die Bauwache urteilt.
     */
    private int zeigeStadtbuerger(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (grundstuecksbuch == null || weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        var stadt = buch.stadtAn(weltschluessel, spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ());
        if (stadt.isEmpty()) {
            sende(spieler, Freistadttext.rechteAntwortZeilen(sprache,
                    new Freistadtbuch.Rechteentscheid(
                            Freistadtbuch.Rechtebescheid.KEINE_STADT,
                            java.util.Optional.empty(), java.util.Set.of()),
                    Tat.BAUEN, true, Spielername::von));
            return Command.SINGLE_SUCCESS;
        }
        sende(spieler, Freistadttext.stadtbuergerZeilen(sprache, stadt.get().name(),
                stadt.get().eigentuemer(),
                de.freimarken.kern.Stadtbuergerschaft.aus(stadt.get(),
                        grundstuecksbuch.inStadt(stadt.get().id())),
                Spielername::von));
        return Command.SINGLE_SUCCESS;
    }

    // --- Teil D3: die Buergerrechte --------------------------------------------

    /**
     * Zeigt, was die Stadtbuerger hier duerfen.
     *
     * <p>Ohne Rechtepruefung und ohne Besitzfrage: Wer in einer Stadt steht, darf lesen,
     * was dort gilt. Dieselbe Entscheidung wie bei {@code zeigeGrundstuecke}.
     */
    private int zeigeRechte(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        var stadt = buch.stadtAn(weltschluessel, spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ());
        if (stadt.isEmpty()) {
            sende(spieler, Freistadttext.rechteAntwortZeilen(sprache,
                    new Freistadtbuch.Rechteentscheid(
                            Freistadtbuch.Rechtebescheid.KEINE_STADT,
                            java.util.Optional.empty(), java.util.Set.of()),
                    Tat.BAUEN, true, Spielername::von));
            return Command.SINGLE_SUCCESS;
        }
        sende(spieler, Freistadttext.rechteZeilen(sprache, stadt.get().name(),
                stadt.get().buergerrechte()));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Schaltet ein Buergerrecht an oder aus.
     *
     * <p>Das WORT wird hier gepruefet und nicht im Kern: {@code setzeRecht} nimmt eine
     * {@link Tat}, und ein unbekanntes Wort ist eine Sache des Befehls - der Spieler hat
     * sich vertippt, und die Vorschlagsliste nennt die drei.
     */
    private int setzeRecht(CommandContext<CommandSourceStack> zusammenhang, boolean an) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        String wort = StringArgumentType.getString(zusammenhang, ARGUMENT_RECHT);
        Tat recht;
        try {
            recht = Tat.ausSchluessel(wort.toLowerCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unbekannt) {
            sende(spieler, Freistadttext.unbekanntesRechtZeilen(sprache, wort));
            return Command.SINGLE_SUCCESS;
        }
        Freistadtbuch.Rechteentscheid entscheid = buch.setzeRecht(weltschluessel,
                spieler.getUniqueId(), spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ(), recht, an);
        sende(spieler, Freistadttext.rechteAntwortZeilen(sprache, entscheid, recht, an,
                Spielername::von));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die drei Rechte als Vorschlag.
     *
     * <p>Aus {@code Tat.values()} und nicht aus einer Liste hier: Ein viertes Recht
     * steht dann ohne Zutun in der Vorschlagsliste. Die SCHLUESSEL werden
     * vorgeschlagen, nicht die Worte aus der Sprachdatei - getippt wird der Schluessel,
     * und ein Vorschlag, den der Befehl nicht annimmt, ist schlimmer als keiner.
     */
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier
            .suggestion.Suggestions> schlageRechteVor(
            CommandContext<CommandSourceStack> zusammenhang,
            com.mojang.brigadier.suggestion.SuggestionsBuilder bauer) {
        String angefangen = bauer.getRemaining().toLowerCase(java.util.Locale.ROOT);
        for (Tat recht : Tat.values()) {
            if (recht.schluessel().startsWith(angefangen)) {
                bauer.suggest(recht.schluessel());
            }
        }
        return bauer.buildFuture();
    }

    private static Player spielerAus(CommandContext<CommandSourceStack> zusammenhang) {
        // Spielerpflichtig wie /laden: Die Zeilen sind fuer ein Chatfenster gemacht, und
        // gegruendet wird fuer jemanden, dem Geld gehoert.
        return zusammenhang.getSource().getExecutor() instanceof Player spieler
                ? spieler
                : null;
    }

    private static void sende(Player wer, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            wer.sendMessage(zeile);
        }
    }

    // --- Teil E1: die Stadtkasse ----------------------------------------------

    /**
     * Zeigt, was in der Kasse liegt - und woher es kam.
     *
     * <p>Ohne Rechtepruefung und ohne Besitzfrage: Wer in einer Stadt steht, darf lesen,
     * was sie einnimmt. Dieselbe Entscheidung wie bei {@link #zeigeRechte} und
     * {@link #zeigeStadtbuerger}.
     */
    private int zeigeKasse(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        sende(spieler, kasse(spieler, spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ()));
        return Command.SINGLE_SUCCESS;
    }

    /** DIE NAHT der Kassenanzeige [E12] - Befehl und Stadtmenue: die Stadt am Block x/z. */
    List<Component> kasse(Player spieler, int x, int z) {
        if (weltschluessel.isEmpty()) {
            return Freistadttext.keineWeltZeilen(sprache);
        }
        Optional<Parzelle> stadt;
        long stand;
        List<Buchung> verlauf;
        try {
            stadt = buch.stadtAn(weltschluessel, x, z);
            if (stadt.isEmpty()) {
                return sprache.bau(FreistadtSatz.KEINE_STADT, 1L, Einsatz.keine());
            }
            stand = buch.kassenstand(stadt.get());
            verlauf = buch.kassenverlauf(stadt.get(), KASSE_ZEILEN);
        } catch (RuntimeException fehler) {
            // Die Ablage oder die Kasse war stumm. Dieselbe Antwort wie im Buch, und
            // gefangen wird hier - der Befehl ist die Stelle, die mit einem Spieler
            // redet.
            protokoll.log(Level.WARNING, "Eine Stadtkasse liess sich nicht lesen - "
                    + typ(fehler), fehler);
            return sprache.bau(FreistadtSatz.GRUNDSTUECK_GESTOERT, 1L, Einsatz.keine());
        }
        return Freistadttext.kassenZeilen(sprache, stadt.get().name(), stand, verlauf,
                zone.get());
    }

    /** Geld aus der Kasse nehmen - nur der Stadtbesitzer. */
    private int hebeAb(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        long betrag = LongArgumentType.getLong(zusammenhang, ARGUMENT_BETRAG);
        sende(spieler, hebeAb(spieler, spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ(), betrag));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * DIE NAHT des Abhebens [E12] - Befehl und Stadtmenue. Das Recht {@link #RECHT_KASSE}
     * fragt SIE: Am Befehl haengt es auch am Zweig (Vorschlagsliste), das Menue ruft nur
     * diese Naht. Besitz und Steuersperre prueft das Buch.
     */
    List<Component> hebeAb(Player spieler, int x, int z, long betrag) {
        if (!spieler.hasPermission(RECHT_KASSE)) {
            return sprache.bau(StadtmenueSatz.KASSE_KEIN_RECHT, 1L, Einsatz.keine());
        }
        if (weltschluessel.isEmpty()) {
            return Freistadttext.keineWeltZeilen(sprache);
        }
        if (betrag < 1L) {
            return kasse(spieler, x, z);
        }
        Freistadtbuch.Kassenentscheid entscheid = buch.hebeAb(weltschluessel,
                spieler.getUniqueId(), x, z, betrag);
        protokolliereAbheben(entscheid, betrag);
        return Freistadttext.abhebenZeilen(sprache, entscheid, Spielername::von);
    }


    // --- Teil E2: der Regeltext -----------------------------------------------

    /**
     * Zeigt die Regeln dieser Stadt.
     *
     * <p>Ohne Rechtepruefung und ohne Besitzfrage: Dass Besucher die Regeln LESEN, ist
     * der ganze Zweck der Sache.
     */
    private int zeigeRegeln(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        Optional<Parzelle> stadt;
        try {
            stadt = buch.stadtAn(weltschluessel, spieler.getLocation().getBlockX(),
                    spieler.getLocation().getBlockZ());
        } catch (RuntimeException fehler) {
            sende(spieler, sprache.bau(FreistadtSatz.GRUNDSTUECK_GESTOERT, 1L,
                    Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        if (stadt.isEmpty()) {
            sende(spieler, sprache.bau(FreistadtSatz.KEINE_STADT, 1L, Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        sende(spieler, Freistadttext.regelnZeilen(sprache, stadt.get()));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Setzt die Regeln - oder loescht sie.
     *
     * @param text {@code null} loescht; so ruft es der Zweig {@code loeschen}
     */
    private int setzeRegeln(CommandContext<CommandSourceStack> zusammenhang,
                            String text) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        Freistadtbuch.Regelentscheid entscheid = buch.setzeRegeln(weltschluessel,
                spieler.getUniqueId(), spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ(), text);
        sende(spieler, Freistadttext.regelAntwortZeilen(sprache, entscheid,
                text == null ? 0 : text.length(), Spielername::von));
        return Command.SINGLE_SUCCESS;
    }


    /**
     * {@code /freistadt stadtrecht} - das Handelsrecht fuer die Stadt hier kaufen.
     *
     * <p>Ohne Argument und ohne Bestaetigung: Der Preis steht in der Datei, der
     * Besitzer steht in seiner Stadt, und gezahlt wird aus der Stadtkasse. Eine
     * Bestaetigungsstufe waere hier anders als beim Rueckweg kein Schutz - gekauft
     * ist gekauft, und es gibt nichts zurueckzurollen.
     */
    private int kaufeStadtrecht(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        Freistadtbuch.Stadtrechtentscheid entscheid = buch.kaufeStadtrecht(
                weltschluessel, spieler.getUniqueId(),
                spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ());
        sende(spieler, Freistadttext.stadtrechtZeilen(sprache, entscheid,
                Spielername::von));
        return Command.SINGLE_SUCCESS;
    }

    /** Das Argument der Verkaufsgebuehr. */
    private static final String ARGUMENT_PROZENT = "prozent";

    /**
     * {@code /freistadt gebuehr [prozent]} - die Verkaufsgebuehr der Stadt hier ansehen oder
     * setzen [Nutzer 07.12.2026].
     */
    private int setzeGebuehr(CommandContext<CommandSourceStack> zusammenhang,
                             Integer prozent) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        sende(spieler, setzeGebuehr(spieler, spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ(), prozent));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * DIE NAHT der Verkaufsgebuehr [E12] - Befehl und Stadtmenue: die Stadt am Block x/z,
     * {@code null} zeigt nur. Besitz und Bereich prueft das Buch.
     */
    List<Component> setzeGebuehr(Player spieler, int x, int z, Integer prozent) {
        return Freistadttext.gebuehrZeilen(sprache, gebuehr(spieler, x, z, prozent),
                Spielername::von);
    }

    /** Der Entscheid der Gebuehr - fuer die Knoepfe des Stadtmenues [E12]. */
    Freistadtbuch.Gebuehrentscheid gebuehr(Player spieler, int x, int z, Integer prozent) {
        if (weltschluessel.isEmpty()) {
            return new Freistadtbuch.Gebuehrentscheid(Freistadtbuch.Gebuehrbescheid.KEINE_STADT,
                    Optional.empty(), 0, 0, 0);
        }
        return buch.setzeGebuehr(weltschluessel, spieler.getUniqueId(), x, z, prozent);
    }

    /** Das Argument der bestaetigten Ausbaustufe. */
    private static final String ARGUMENT_STUFE = "stufe";

    /**
     * {@code /freistadt ausbau [bestaetigen <stufe>]} - die Ausbaustufe der Stadt hier
     * ansehen oder kaufen [07.12.2026, C1]. Nach einem Kauf hoeren es die Buerger der
     * Stadt, die gerade da sind.
     */
    private int baueAus(CommandContext<CommandSourceStack> zusammenhang, int zielstufe) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        sende(spieler, baueAus(spieler, spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ(), zielstufe));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * DIE NAHT des Ausbaus [E12] - Befehl und Stadtmenue: die Stadt am Block x/z.
     * {@code zielstufe} 0 zeigt nur; sonst kauft sie GENAU diese Stufe (ein zweites Ja mit
     * derselben Zielstufe ist veraltet). Besitz, Kasse und Steuersperre prueft das Buch.
     */
    List<Component> baueAus(Player spieler, int x, int z, int zielstufe) {
        if (weltschluessel.isEmpty()) {
            return Freistadttext.keineWeltZeilen(sprache);
        }
        Freistadtbuch.Ausbauentscheid entscheid = ausbau(spieler, x, z, zielstufe);
        de.freimarken.kern.Ausbauwerte werte = ausbauwerte();
        List<Component> zeilen = Freistadttext.ausbauZeilen(sprache, entscheid, werte,
                grundstuecksbuch.verkaufsgebuehrProzent(), Spielername::von);
        if (entscheid.bescheid() == Freistadtbuch.Ausbaubescheid.AUSGEBAUT) {
            Parzelle stadt = entscheid.stadt().orElseThrow();
            List<Component> ansage = Freistadttext.ausbauAnsage(sprache, stadt.name(),
                    entscheid.stufe(), werte.kante(entscheid.stufe()));
            try {
                for (var buerger : de.freimarken.kern.Stadtbuergerschaft.aus(stadt,
                        grundstuecksbuch.inStadt(stadt.id()))) {
                    Player da = org.bukkit.Bukkit.getPlayer(buerger.wer());
                    if (da != null && !da.getUniqueId().equals(spieler.getUniqueId())) {
                        sende(da, ansage);
                    }
                }
            } catch (RuntimeException fehler) {
                // Die Ansage ist Zierde - der Ausbau ist gebucht.
            }
        }
        return zeilen;
    }

    /** Der Entscheid des Ausbaus - auch fuer die Seiten des Stadtmenues [E12]. */
    Freistadtbuch.Ausbauentscheid ausbau(Player spieler, int x, int z, int zielstufe) {
        return buch.baueAus(weltschluessel, spieler.getUniqueId(), x, z, zielstufe);
    }

    /** Die Ausbauwerte - AUS, wenn es keinen Ausbau gibt [E12]. */
    de.freimarken.kern.Ausbauwerte ausbauwerte() {
        return buch == null ? de.freimarken.kern.Ausbauwerte.AUS
                : buch.ausbau().map(de.freimarken.kern.Stadtausbau::werte)
                        .orElse(de.freimarken.kern.Ausbauwerte.AUS);
    }
}
