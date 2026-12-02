package de.freimarken.paper;

import com.mojang.brigadier.Command;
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
import de.freimarken.kern.Tat;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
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
     * Parzelle in der Marktstadt.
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
     * Das Serverprotokoll - gebraucht fuer GENAU DREI Faelle.
     *
     * <p>Den verlorenen Erloes eines Grundstuecksverkaufs: Das Geld ist abgebucht, das
     * Grundstueck uebertragen, und die Gutschrift an den Verkaeufer ist gescheitert.
     * Dass das nur hier protokolliert wird und nicht im Kern, ist Absicht - WAS eine
     * verlorene Gutschrift bedeutet, entscheidet der Betreiber.
     *
     * <p>Den Schmuck einer beendeten Stadt, der sich nicht raeumen liess
     * [Plan 15 Zeile 18a]: Der Kern faengt den Fehler, damit das Geld danach ankommt, und
     * gibt ihn im {@link Freistadtbuch.Endeentscheid} heraus - geschrieben wird er hier.
     *
     * <p>Und die Auszahlung einer beendeten Stadt, die nicht ankam [R2]: Der Satz an den
     * Spieler verspricht, dass der Betrag im Serverprotokoll steht - hier wird er
     * geschrieben, mit beiden Betraegen und dem Fehlertyp. Ebenso ein Ende, das eine
     * Stoerung anhielt, mit Schritt und Fehlertyp [R3].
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

    LiteralCommandNode<CommandSourceStack> freistadt() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(this::zeigeListe)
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
        sende(spieler, Freistadttext.listeZeilen(sprache, buch.staedte(weltschluessel),
                Spielername::von));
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
        // Das Guthaben VOR dem Versuch, denn danach ist es abgebucht: Die Absage
        // "zu wenig Mark" nennt, was fehlt, und das rechnet sich nur gegen den Stand
        // von vorher.
        long guthaben = kasse.guthaben(spieler.getUniqueId());
        Freistadtbuch.Entscheid entscheid =
                buch.gruende(weltschluessel, spieler.getUniqueId(), getippt, erlaubt);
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
            return rueckfrageGestoert(spieler, "Rueckfrage: Stadt am Standort suchen", fehler,
                    Optional.empty(), "");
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
        // [R5, Gutachten R4 Fund 1] Auch die BETRAEGE im Fang: Der Kassenstand fragt die
        // Datenbank, und stand er draussen, sah der Spieler bei einem Ausfall die
        // Fehlermeldung des Servers - ohne Satz und ohne Protokollzeile.
        long erstattung;
        long kassenstand;
        try {
            erstattung = buch.erstattungFuer(stadt.get());
            kassenstand = buch.kassenstand(stadt.get());
        } catch (RuntimeException fehler) {
            return rueckfrageGestoert(spieler, "Rueckfrage: Erstattung und Kassenstand lesen",
                    fehler, stadt, "");
        }
        sende(spieler, Freistadttext.aufgabeFrageZeilen(sprache, stadt.get(), erstattung,
                kassenstand));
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
        sende(spieler, Freistadttext.endeZeilen(sprache, entscheid, ""));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Eine Rueckfrage, die nicht lesen konnte - GESTOERT mit dem Schritt fuer das
     * Protokoll [R3]. Dieselbe Antwort und dieselbe Zeile wie die Tat: Sonst stuende die
     * Stoerung einer Rueckfrage nirgends. Die Folge ist NICHTS, denn eine Rueckfrage liest
     * nur [R5].
     *
     * @param stadt   die Stadt, wenn sie schon gefunden war - fuer Name und Kasse in der
     *                Zeile [R5]
     * @param getippt der Name, den das Team getippt hat; bei der Rueckfrage zum Aufgeben leer
     */
    private int rueckfrageGestoert(Player spieler, String schritt, RuntimeException fehler,
            Optional<Parzelle> stadt, String getippt) {
        Freistadtbuch.Endeentscheid gestoert = new Freistadtbuch.Endeentscheid(
                Freistadtbuch.Endebescheid.GESTOERT, stadt, 0L, 0L, Optional.empty(),
                Optional.empty(), Optional.of(Freistadtbuch.Stoerung.beimLesen(schritt,
                        fehler)));
        protokolliereEnde(gestoert, getippt);
        sende(spieler, Freistadttext.endeZeilen(sprache, gestoert, getippt));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Der Anker eines beendeten Endes in der Protokollzeile, direkt hinter der Kasse
     * [R8, Gutachten R7]: Die INFO-Zeile eines gelungenen Endes und die GELD_HAENGT-Zeile
     * bauen ihn ein, die UNGEWISS-Zeile zitiert ihn - EINE Stelle, damit Anweisung und
     * Zeilen nicht auseinanderlaufen.
     */
    private static final String IST_BEENDET = ") ist beendet";

    /**
     * Die Zeilen eines Endes fuer das Protokoll - alle mit dem Fehlertyp, denn ein
     * Programmfehler darf nicht wie eine Netzstoerung aussehen. Beide Wege zum Ende -
     * aufgeben und raeumen - gehen hier durch.
     *
     * <p><b>Haengt das Geld (GELD_HAENGT), eine SEVERE-Zeile</b> [R2, R1-G1; R3]: Die Stadt
     * ist weg, und der Satz an den Spieler sagt "der Betrag steht im Serverprotokoll". Die
     * Zeile nennt beide Betraege, was davon ankam, WO das Kassengeld liegt (noch auf dem
     * Konto der Stadt, mit Kennung, oder abgehoben und nicht gutgeschrieben) und welcher
     * Betrag von Hand gutzuschreiben ist. [R9, Gutachten R8 Fund 1] Ein WERFENDER Schritt
     * ist dabei nicht bestaetigt, nicht gescheitert - die Zeile laesst den Betreiber zuerst
     * im Buch dieses Versuchs nachsehen ({@code gebucht}) und nennt nur "hoechstens".
     *
     * <p><b>Hielt eine Stoerung das Ende an (GESTOERT), eine Zeile mit Stadt, Schritt und
     * Fehlertyp</b> [R3, R2-Fund 4], Stufe und Schluss je {@link Freistadtbuch.Stoerung.Folge}
     * [R5, Gutachten R4 Fund 2]: NICHTS ist WARNING ("Entfernt ist nichts."). TEILWEISE ist
     * SEVERE und nennt "mindestens" so viele entfernte Grundstuecke - das werfende ist
     * ungewiss. UNGEWISS ist SEVERE und nennt, was der Betreiber zum Ausgleichen von Hand
     * braucht, falls die Stadt doch weg ist: id, Besitzer, Konto der Stadt und die VOR dem
     * Entfernen gelesenen Betraege - und davor, woran er an spaeteren Zeilen zur selben
     * Kasse sieht, ob ein spaeterer Versuch schon gezahlt hat [R6, Gutachten R5 Fund 1; R8,
     * Gutachten R7; {@code wennWeg}].
     *
     * <p><b>Ein gelungenes Ende (BEENDET), eine INFO-Zeile mit der Kasse</b> [R8, Gutachten
     * R7 Funde 1 und 2]: An ihr erkennt eine fruehere UNGEWISS-Zeile, dass gezahlt ist. Die
     * GELD_HAENGT-Zeile traegt dieselbe Kasse im Kopf. Beide bauen den Anker aus
     * {@code IST_BEENDET}, und {@code wennWeg} zitiert ihn von dort.
     *
     * <p><b>Liess sich der Schmuck nicht raeumen, eine WARNING-Zeile</b>: eine Waise ohne
     * Folgen fuer den Spieler - die Kasse kehrt nie wieder, und die Karte liest nur
     * lebende Staedte. Die Zeile nennt die Kasse, damit sie von Hand zu raeumen ist.
     *
     * @param getippt der Name, den das Team getippt hat - fuer die Zeile, wenn die Stadt
     *                gar nicht erst gefunden wurde; beim Aufgeben leer
     */
    private void protokolliereEnde(Freistadtbuch.Endeentscheid entscheid, String getippt) {
        Optional<Parzelle> stadt = entscheid.stadt();
        String name = stadt.map(Parzelle::name)
                .orElse(getippt == null || getippt.isEmpty() ? "?" : getippt);
        String konto = stadt.map(eine -> String.valueOf(eine.kasse())).orElse("?");
        String besitzer = stadt.map(eine -> String.valueOf(eine.eigentuemer())).orElse("?");
        entscheid.zahlung().ifPresent(zahlung -> {
            // [R9, Gutachten R8 Fund 1] Ein WERFENDES Gutschreiben oder Abheben ist
            // ungewiss, nicht gescheitert: Ging der Commit durch und nur die Antwort
            // verloren, ist das Geld gebucht. Darum fragt die Zeile bei jedem nicht
            // bestaetigten Schritt zuerst das Buch - hier taugt die Buchung als Merkmal, denn
            // es ist DIESER Versuch: Konto, Grund und Betrag, kurz vor dieser Zeile. Die
            // Schluessel stehen als Text: Eine Nennung des Grundes hier zaehlte die
            // Kontentafel des Managers als geteilten Grund. FreistadtBefehlTest bindet sie an
            // die Schluessel der Gruende.
            String erstattung = zahlung.erstattungAngekommen() ? "angekommen"
                    : "NICHT bestaetigt - " + gebucht(besitzer, "freistadt_aufgegeben",
                            entscheid.erstattung()) + ", ist sie doch angekommen";
            String kassengeld = switch (zahlung.kassengeld()) {
                case GUTGESCHRIEBEN -> entscheid.kasse() == 0L ? "keines"
                        : "angekommen";
                case AUF_DEM_STADTKONTO -> "nicht abgehoben - es zaehlt, was in der Tabelle"
                        + " kassen bei spieler = '" + konto + "' (Spalte mark) liegt: das dort"
                        + " abheben (STADTKASSE_ABGEHOBEN) und dem Besitzer gutschreiben"
                        + " (STADTKASSE_AUSGEZAHLT); fehlt es dort und "
                        + gebucht(konto, "stadtkasse_abgehoben", -entscheid.kasse())
                        + ", ist es doch abgehoben - dann nur gutschreiben";
                case ABGEHOBEN -> "vom Konto der Stadt " + konto + " abgehoben, die Gutschrift"
                        + " ist NICHT bestaetigt - " + gebucht(besitzer, "stadtkasse_ausgezahlt",
                                entscheid.kasse()) + ", ist sie doch angekommen; sonst dem"
                        + " Besitzer gutschreiben (STADTKASSE_AUSGEZAHLT)";
            };
            protokoll.log(java.util.logging.Level.SEVERE, "Freistadt " + name + " (Kasse "
                    + konto + IST_BEENDET + ", aber die Auszahlung an ihren Besitzer "
                    + besitzer
                    + " ging nicht ganz durch - " + zahlung.fehler().getClass()
                            .getSimpleName() + ": " + zahlung.fehler().getMessage()
                    + ". Erstattung " + entscheid.erstattung() + " Mark"
                    + " (FREISTADT_AUFGEGEBEN): " + erstattung
                    + ". Kassengeld " + entscheid.kasse() + " Mark: " + kassengeld
                    + ". Von Hand gutzuschreiben: hoechstens " + entscheid.ausstehend()
                    + " Mark an "
                    + besitzer + " - was nach diesen Pruefungen fehlt.", zahlung.fehler());
        });
        // [R8, Gutachten R7 Funde 1 und 2] Ein gelungenes Ende sagt es mit der KASSE der
        // Stadt: An ihr erkennt eine fruehere UNGEWISS-Zeile, dass ein spaeterer Versuch
        // gezahlt hat (wennWeg). Nur in die Konsole; kein Spieler liest sie.
        if (entscheid.bescheid() == Freistadtbuch.Endebescheid.BEENDET) {
            protokoll.info("Freistadt " + name + " (Kasse " + konto + IST_BEENDET
                    + " und ausgezahlt - Erstattung " + entscheid.erstattung() + " Mark"
                    + " (FREISTADT_AUFGEGEBEN), Kassengeld " + entscheid.kasse() + " Mark"
                    + " (STADTKASSE_AUSGEZAHLT) an den Besitzer " + besitzer + ".");
        }
        entscheid.stoerung().ifPresent(stoerung -> {
            // [R5, Gutachten R4 Fund 2] Je Folge Stufe und Schluss - ein switch OHNE
            // default wie in Freistadttext.endeZeilen: Eine vierte Folge bricht beide
            // Stellen zugleich.
            java.util.logging.Level stufe = switch (stoerung.folge()) {
                case NICHTS -> java.util.logging.Level.WARNING;
                case TEILWEISE, UNGEWISS -> java.util.logging.Level.SEVERE;
            };
            String schluss = switch (stoerung.folge()) {
                case NICHTS -> "Entfernt ist nichts.";
                case TEILWEISE -> "Entfernt sind mindestens " + stoerung.entfernt()
                        + " Grundstueck(e) des Besitzers; ob auch das werfende weg ist, ist"
                        + " ungewiss. Die Stadtzeile ist unberuehrt, die Stadt steht - ein"
                        + " neuer Versuch, der durchgeht, beendet sie ganz und zahlt.";
                // [R9, Gutachten R8 Fund 2] Ob sie steht, zeigt die KASSE, nicht die id: Eine
                // AUTO_INCREMENT-Nummer kann nach einem Neustart der Datenbank wiederkommen.
                case UNGEWISS -> "OB DIE STADT WEG IST, IST UNGEWISS - nachsehen, ob in der"
                        + " Tabelle parzellen noch eine Zeile mit kasse = '" + konto + "'"
                        + " steht (nicht nach der id " + stadt.map(eine -> String.valueOf(
                                eine.id())).orElse("?") + " - sie kann nach einem Neustart"
                        + " der Datenbank neu vergeben sein). Steht sie, beendet ein neuer"
                        + " Versuch sie ganz und zahlt. " + wennWeg(stoerung, besitzer, konto)
                        + " Schon entfernt: " + stoerung.entfernt()
                        + " Grundstueck(e) des Besitzers.";
            };
            protokoll.log(stufe, "Freistadt " + name + " (Kasse " + konto + ") liess sich"
                    + " nicht beenden - Schritt \"" + stoerung.schritt() + "\": "
                    + stoerung.fehler().getClass().getSimpleName() + ": "
                    + stoerung.fehler().getMessage() + ". Geld ist keines geflossen. "
                    + schluss, stoerung.fehler());
        });
        entscheid.schmuck().ifPresent(fehler -> protokoll.log(
                java.util.logging.Level.WARNING, "Freistadt "
                        + entscheid.stadt().map(Parzelle::name).orElse("?")
                        + " ist beendet, aber ihr Schmuck (Stadtbanner, Kartenfarbe) liess"
                        + " sich nicht raeumen - " + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ". Von Hand zu raeumen in kosmetik_besitz"
                        + " mit traeger = " + entscheid.stadt().map(Parzelle::kasse)
                                .map(String::valueOf).orElse("?") + ".", fehler));
    }

    /**
     * Die Frage nach EINER Buchung desselben Versuchs fuer die GELD_HAENGT-Zeile [R9,
     * Gutachten R8 Fund 1]: Konto, Grund (der Schluessel, so wie er in der Spalte steht)
     * und Betrag, kurz vor der Zeile.
     */
    private static String gebucht(String spieler, String grund, long betrag) {
        return "steht in der Tabelle buchungen bei spieler = '" + spieler + "' kurz vor"
                + " dieser Zeile (Spalte zeitpunkt, in UTC) grund = '" + grund
                + "' mit betrag = " + betrag;
    }

    /**
     * Was der Betreiber tut, wenn die Stadt nach UNGEWISS weg ist - der Schluss der
     * SEVERE-Zeile [R6, Gutachten R5 Fund 1].
     *
     * <p><b>Nicht der Bestand der Stadt entscheidet</b> [R6, Gutachten R5 Fund 1]: Weg ist
     * sie auch, wenn ein SPAETERER Versuch sie beendet und bezahlt hat. Hielt die Datenbank
     * das Entfernen nicht fest, steht die Stadt, und der Spieler versucht es, wie sein Satz
     * verlangt, noch einmal. Hielt sie es fest, findet ein zweiter Versuch die Stadt noch
     * bis zu {@code ZwischenspeicherLager.VERFALL} lang im Zwischenspeicher, loescht keine
     * Zeile und zahlt regulaer.
     *
     * <p><b>Es entscheiden die spaeteren Zeilen zur KASSE der Stadt</b> [R8, Gutachten R7
     * Funde 1 und 2]: Ein gelungenes Ende schreibt eine INFO-Zeile mit der Kasse, ein Ende
     * mit haengendem Geld traegt sie im Kopf seiner SEVERE-Zeile - beide mit dem Anker
     * {@code IST_BEENDET}. Gibt es eine solche Zeile, gilt nur jene; von mehreren
     * UNGEWISS-Zeilen derselben Kasse gilt nur die letzte. Die Kasse ist eine Zufallskennung
     * und kehrt nie wieder. Name, Besitzer und Buchung taugen nicht, und R6/R7 fragten noch
     * das Buch: Ein Name wird nach dem Ende frei, und eine neue Stadt desselben Besitzers
     * hat dieselbe Erstattung - ihre Buchung FREISTADT_AUFGEGEBEN saehe aus wie die Zahlung
     * fuer diese.
     *
     * <p><b>Das Kassengeld fragt den Stand des Stadtkontos</b> [R7, Gutachten R6 Fund 2]:
     * Was dort liegt, steht aus; ein gelungenes Ende hat es abgehoben, und ein zweites
     * Abheben scheitert am leeren Konto. Ist beides 0, ist nichts zu zahlen.
     */
    private static String wennWeg(Freistadtbuch.Stoerung stoerung, String besitzer,
                                  String konto) {
        if (stoerung.erstattung() == 0L && stoerung.kassenstand() == 0L) {
            return "Ist sie weg, ist nichts zu zahlen: Erstattung und Kassengeld waren beide 0.";
        }
        StringBuilder schluss = new StringBuilder("Ist sie weg, gilt zuerst: Steht spaeter"
                + " im Protokoll eine Zeile mit '(Kasse " + konto + IST_BEENDET + "' -"
                + " ausgezahlt oder mit eigener Anweisung -, gilt nur jene; steht dort zur"
                + " Kasse " + konto + " noch eine Zeile mit 'OB DIE STADT WEG IST, IST"
                + " UNGEWISS', gilt nur die letzte - hier ist dann nichts zu tun. Massgeblich"
                + " ist die Kasse, nicht Name oder Besitzer: Ein Name wird nach dem Ende frei,"
                + " und eine neue Stadt desselben Besitzers hat dieselbe Erstattung. Sonst"
                + " steht von Hand aus:");
        if (stoerung.erstattung() > 0L) {
            schluss.append(" Erstattung " + stoerung.erstattung() + " Mark"
                    + " (FREISTADT_AUFGEGEBEN) an den Besitzer " + besitzer + ".");
        }
        if (stoerung.kassenstand() > 0L) {
            schluss.append(" Kassengeld: Es zaehlt der Stand des Kontos der Stadt (Tabelle"
                    + " kassen, spieler = '" + konto + "', Spalte mark) - was dort noch liegt;"
                    + " vor dem Entfernen waren es " + stoerung.kassenstand() + " Mark."
                    + " Das dort abheben (STADTKASSE_ABGEHOBEN) und dem Besitzer gutschreiben"
                    + " (STADTKASSE_AUSGEZAHLT).");
        }
        return schluss.toString();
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
            return rueckfrageGestoert(spieler, "Rueckfrage: Stadt nach Namen suchen", fehler,
                    Optional.empty(), getippt);
        }
        if (stadt.isEmpty()) {
            sende(spieler, Freistadttext.endeZeilen(sprache, new
                    Freistadtbuch.Endeentscheid(Freistadtbuch.Endebescheid.KEINE_STADT,
                            Optional.empty(), 0L, 0L), getippt));
            return Command.SINGLE_SUCCESS;
        }
        // [R5, Gutachten R4 Fund 1] Die Betraege im Fang - wie bei der Rueckfrage zum
        // Aufgeben.
        long erstattung;
        long kassenstand;
        try {
            erstattung = buch.erstattungFuer(stadt.get());
            kassenstand = buch.kassenstand(stadt.get());
        } catch (RuntimeException fehler) {
            return rueckfrageGestoert(spieler, "Rueckfrage: Erstattung und Kassenstand lesen",
                    fehler, stadt, getippt);
        }
        sende(spieler, Freistadttext.raeumungFrageZeilen(sprache, stadt.get(), erstattung,
                kassenstand));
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
        sende(spieler, Freistadttext.endeZeilen(sprache, entscheid, getippt));
        return Command.SINGLE_SUCCESS;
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
     *
     * <p>Der VERLORENE ERLOES wird hier protokolliert und nicht im Kern: Was eine
     * gescheiterte Gutschrift bedeutet, entscheidet der Betreiber. Die Zeile nennt
     * beide Namen und den Betrag, damit sie von Hand zu heilen ist.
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
                kaeufer.getLocation().getBlockZ(),
                (wer, betrag, fehler) -> protokoll.log(java.util.logging.Level.SEVERE,
                        "Ein Grundstueck ist verkauft, aber " + Spielername.von(wer)
                                + " hat seine " + betrag + " Mark NICHT bekommen. Von"
                                + " Hand gutzuschreiben - der Besitzerwechsel ist"
                                + " vollzogen, und ein Zuruecknehmen waere schlimmer:"
                                + " Es koennte Geld aus dem Nichts schaffen.", fehler));

        java.util.UUID verkaeufer = vorher.map(
                de.freimarken.kern.Grundstueck::eigentuemer).orElse(null);
        sende(kaeufer, Freistadttext.kaufZeilen(sprache, entscheid,
                verkaeufer == null ? "?" : Spielername.von(verkaeufer), guthaben));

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
                sende(derAndere, Freistadttext.verkaufZeilen(sprache, entscheid,
                        kaeufer.getName(),
                        grundstuecksbuch.verkaufsgebuehrProzent()));
            }
        }
        return Command.SINGLE_SUCCESS;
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
        sende(spieler, Freistadttext.aufgeloestZeilen(sprache, entscheid,
                grundstuecksbuch.hoechstzellen(),
                kasse.guthaben(spieler.getUniqueId())));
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
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        Optional<Parzelle> stadt;
        long stand;
        List<Buchung> verlauf;
        try {
            stadt = buch.stadtAn(weltschluessel, spieler.getLocation().getBlockX(),
                    spieler.getLocation().getBlockZ());
            if (stadt.isEmpty()) {
                sende(spieler, sprache.bau(FreistadtSatz.KEINE_STADT, 1L,
                        Einsatz.keine()));
                return Command.SINGLE_SUCCESS;
            }
            stand = buch.kassenstand(stadt.get());
            verlauf = buch.kassenverlauf(stadt.get(), KASSE_ZEILEN);
        } catch (RuntimeException fehler) {
            // Die Ablage oder die Kasse war stumm. Dieselbe Antwort wie im Buch, und
            // gefangen wird hier - der Befehl ist die Stelle, die mit einem Spieler
            // redet.
            sende(spieler, sprache.bau(FreistadtSatz.GRUNDSTUECK_GESTOERT, 1L,
                    Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        sende(spieler, Freistadttext.kassenZeilen(sprache, stadt.get().name(), stand,
                verlauf, zone.get()));
        return Command.SINGLE_SUCCESS;
    }

    /** Geld aus der Kasse nehmen - nur der Stadtbesitzer. */
    private int hebeAb(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (weltschluessel.isEmpty()) {
            sende(spieler, Freistadttext.keineWeltZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        long betrag = LongArgumentType.getLong(zusammenhang, ARGUMENT_BETRAG);
        Freistadtbuch.Kassenentscheid entscheid = buch.hebeAb(weltschluessel,
                spieler.getUniqueId(), spieler.getLocation().getBlockX(),
                spieler.getLocation().getBlockZ(), betrag);
        sende(spieler, Freistadttext.abhebenZeilen(sprache, entscheid,
                Spielername::von));
        return Command.SINGLE_SUCCESS;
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
}
