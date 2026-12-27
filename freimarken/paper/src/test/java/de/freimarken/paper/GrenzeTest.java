package de.freimarken.paper;

import de.freimarken.kern.Blockbuchwerte;
import de.freimarken.kern.Blocktat;
import de.freimarken.kern.Tat;
import de.freimarken.kern.Wirtschaftsstand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Huterin - drei Tore, die bei JEDER Aenderung rot werden.
 *
 * <p>Sie bewacht die eine Zusage, die kein Typ traegt: Ein Spielersatz entsteht nicht mehr
 * im Quelltext. Ein Verbot waere mit einer Konstante zu umgehen, darum sind es Tore und
 * keine Verbote: Die Menge der Dateien, die Farbe nennen, und die Menge der Dateien, die
 * senden, sind FESTGENAGELT und werden in jedem Bauschritt um dessen Dateien kuerzer. Weil
 * {@code assertEquals} in beide Richtungen prueft, ist jede dieser Proben rot, wenn ein
 * Schritt seine Datei vergisst (Menge zu gross) UND wenn irgendwo neue Farbe auftaucht
 * (Menge zu klein). Jede Aenderung an diesen Listen ist damit absichtlich - das ist der
 * ganze Zweck.
 *
 * <p>Die Begruendung "wer senden will, braucht eine Farbe" ist gemessen FALSCH:
 * {@code Component.text("Das geht so nicht.")} ohne Farbe laesst sich senden und erscheint
 * weiss. Darum gibt es das zweite Tor auf den SENDEWEG und nicht nur das auf die Farbe.
 *
 * <p><b>Die zwei Mengen allein genuegen nicht, und das ist gemessen.</b> Fuer eine Datei,
 * die in BEIDEN Mengen bleiben darf - {@code ParzellenBefehle.java} bleibt im Sendeweg,
 * weil der Zweig die Zeilen selbst hinausschickt -, faengt keines der zwei Tore etwas:
 * {@code spieler.sendMessage(Component.text("Hier gibt es keine Parzellen."))} statt eines
 * Aufrufs der reinen Methode liess beide Mengen unveraendert und 356 Proben gruen, und ein
 * ganz WEGGEFALLENER Sendeaufruf ebenso. Darum zaehlen die Tafeln darunter: wie oft
 * jede Datei sendet ({@link #jedeDateiSendetGenauSoOft}) und wie oft jede reine Methode
 * von {@code ParzellenBefehle} aufgerufen wird
 * ({@link #jedeZeilenmethodeWirdGenauSoOftAufgerufen}). Die erste faengt einen
 * weggefallenen und einen verdoppelten Sendeaufruf, die zweite einen handgeschriebenen
 * Satz anstelle eines Aufrufs und einen Zweig, der die falsche Methode waehlt.
 *
 * <p>Dieselbe Zaehlung tragen seit dem 05.11.2026 die zwei Dateien von Schritt 4:
 * {@code SpielzeitBefehle} ({@link #jedeAbsageDerSpielzeitWirdGenauSoOftAufgerufen}) und
 * {@code Spielzeittext}
 * ({@link #jedeSatzmethodeVonSpielzeittextWirdGenauSoOftAufgerufen}). Beide kamen mit
 * Schritt 4 aus der Farbmenge heraus und standen bis dahin ohne Tafel da - derselbe
 * handgeschriebene Satz, der bei {@code ParzellenBefehle} 356 Proben gruen liess, blieb
 * dort vollstaendig gruen. Fuer {@code Spielzeittext.java} ist diese Zaehlung sogar der
 * EINZIGE Nagel, den es geben kann: Die Datei sendet gar nicht, also sagt
 * {@link #SENDESTELLEN} ueber sie nichts.
 *
 * <p><b>Der erste Teil von Schritt 5 brachte die Lehre, die eine Zaehlung nicht geben
 * kann.</b> {@code Reise} und {@code Aufwaermzeit} sind aus der Farbmenge heraus, aber
 * ihre Zahlen in {@link #SENDESTELLEN} sind gemessen GLEICH geblieben - sieben und zwei,
 * vorher wie nachher. Dagegen stehen hier sechs neue Tafeln in vier Fehlerklassen,
 * und jede faengt eine eigene, nachgewiesen durch je einen Eingriff, der sonst gruen
 * blieb:
 *
 * <ul>
 *   <li>{@link #AUFRUFE_IN_REISE} und {@link #AUFRUFE_IN_AUFWAERMZEIT} zaehlen auch die
 *       {@code sende...} und nicht nur die {@code ...Zeilen}. Das musste so sein, weil
 *       das {@code forEach} hier INNERHALB der Sendemethode steht: Ein ganz
 *       weggefallener Aufruf im Zweig laesst {@link #SENDESTELLEN} unveraendert, und der
 *       Spieler liest gar nichts.</li>
 *   <li>{@link #HINDERNISPAARE_IN_REISE} und {@link #ABBRUCHPAARE_IN_AUFWAERMZEIT} paaren
 *       eine WACHE mit ihrer Antwort. Beide Bereiche haben zwei Saetze, die sich in genau
 *       einem Wort unterscheiden; ein Tausch zwischen ihren Wachen laesst jede Zahl
 *       gleich, und {@code SendewegTest} geht die Aufzaehlung durch und sieht die
 *       Bedingung nicht.</li>
 *   <li>{@link #REISEPAARE_IN_ANFRAGENBEFEHLE} haelt die eine Stelle des Projekts, an der
 *       der Empfaenger eines Satzes und der darin genannte Name von ZWEI verschiedenen
 *       Spielern kommen - und seit dem Nachzug auch die zwei Ternaere darueber, die
 *       diese Richtung ausrechnen.</li>
 *   <li>{@link #ZWEIGPAARE_IN_REISE} paart einen ZWEIG mit dem Sendeweg, den er ruft.
 *       Das ist eine Lage HOEHER als die zwei Punkte darueber, und sie stand nirgends:
 *       Alle drei Sendewege von {@code Reise} tragen dieselbe Signatur und tauschen
 *       darum widerstandslos die Plaetze.</li>
 * </ul>
 *
 * <p><b>Der zweite Teil von Schritt 5 brauchte dagegen KEINE Paartafel, und das gehoert
 * aufgeschrieben, damit niemand eine leere nachbaut.</b> {@code WarpBefehle} und
 * {@code RueckwegBefehle} senden an GENAU EINEN Empfaenger, immer den Tipper - es gibt
 * keinen zweiten Spieler zu vertauschen. Und ihre vier Zweige waehlen Methoden mit
 * verschiedenen Signaturen, ein Tausch uebersetzt also nicht einmal. Die eine Falle dieser
 * zwei Dateien ist ein vertauschter WERT: In der Absage "Die Welt ... gibt es gerade
 * nicht." sind die getippte Eingabe und der aufgeloeste Weltname gleichzeitig greifbar und
 * vom selben Typ. Dagegen steht keine Tafel hier, sondern {@code AufrufstelleTest} 34r -
 * die Probe laeuft den ECHTEN Zweig mit {@code /warp KORNMARK} durch und liest mit, dass
 * "kornmark" im Satz steht. Diese zwei Befehle sind die ersten des Projekts, deren Zweige
 * ohne Server WIRKLICH aufrufbar sind: In allen Absagen fassen sie {@code Reise} nicht an.
 * Hier stehen darum nur zwei Zaehltafeln ({@link #AUFRUFE_IN_WARPBEFEHLE},
 * {@link #AUFRUFE_IN_RUECKWEGBEFEHLE}) fuer das eine, was eine durchlaufende Probe nicht
 * sieht: einen handgeschriebenen Satz mit demselben Wortlaut.
 *
 * <p><b>Schritt 6 brachte die Lage, in der eine Zaehltafel von vornherein nichts
 * sagen KANN:</b> {@code Schutzwache} hat VIER Wortlaute und genau EINE Sendestelle.
 * Ihre Zahl in {@link #SENDESTELLEN} ist darum gemessen gleich geblieben - eine Eins,
 * vorher wie nachher -, und sie bleibt eine Eins, was auch vertauscht wird. Dagegen
 * steht fuer die Wahl des Wortlauts EINE Tafel, {@link #WACHENPAARE_IN_SCHUTZWACHE},
 * und sie traegt zwei Fehlerklassen in vier Zeilen: welche Wache welchen Satz waehlt
 * (mit BEIDEN Seiten des Grenzternaers, denn genau dessen Drehung lief in Schritt 5
 * gruen durch) und woher der genannte NAME kommt. Beide sind durch je einen Eingriff
 * belegt, der sonst gruen blieb.
 *
 * <p>Fuer den ganzen Schritt wurden es mehr: {@link #SENDEPAARE_IN_ANKUNFTSWACHE} fuer
 * die zweite Wache, vier Muster fuer ihre Formen, und im Nachzug noch
 * {@link #ARTEN_IN_WACHESATZ}, {@link #DROSSEL_UND_BALKEN_IN_SCHUTZWACHE} und
 * {@link #FARBTAG_ERLAUBT} - jede fuer einen Eingriff, der ohne sie gruen durchlief.
 *
 * <p><b>Der zweite Zug von Schritt 6 zeigte dieselbe Luecke bei ZWEI Sendestellen</b>,
 * und das ist die Lehre daraus: Nicht die ZAHL der Sendestellen entscheidet, ob eine
 * Zaehltafel genuegt, sondern ob zwei Saetze derselben Datei vertauschbar sind.
 * {@code Ankunftswache} hat zwei Saetze und zwei Sendestellen - gemessen zwei vorher
 * und zwei nachher -, aber beide sind grau, gehen an denselben Empfaengertyp und ihre
 * Methoden tragen dieselbe Signatur. Dagegen steht {@link #SENDEPAARE_IN_ANKUNFTSWACHE},
 * belegt durch einen Eingriff, bei dem ausser 31s keine einzige Probe rot wurde.
 * {@code Portalwache} brauchte dagegen KEINE Paartafel: Seine zwei Chatzeilen sind EIN
 * Schluessel mit einer Umbruchmarke geworden, es gibt also nur noch einen Satz, und
 * seine Zahl hier ist von 2 auf 1 gefallen. Was dort zu vertauschen bliebe - die
 * Reihenfolge der zwei Zeilen - liegt jetzt in der Datei und wird von
 * {@code BildGleichTest} 11 in EINER Tabellenzeile gehalten.
 *
 * <p><b>Gelesen wird der Quelltext OHNE Kommentare</b> ({@link Quellen#ohneKommentare}).
 * Vorher nahm {@link #jederSchluesselWirdGesendet} eine Nennung im Javadoc als Benutzung,
 * und ein Schluessel konnte aus dem Programm verschwinden, solange sein Name in einem
 * Kommentar stand. Dasselbe galt fuer jede Zaehlung hier: Ein Javadoc, das eine
 * Sendestelle zitiert, haette mitgezaehlt.
 */
class GrenzeTest {

    /**
     * Die Dateien, die JETZT noch Farbe nennen duerfen - nach Schritt 5, erster Teil.
     *
     * <p>Nach Schritt 1 waren das alle elf Sender: Dort war kein Spielersatz umgezogen,
     * also konnte keine Farbe verschwunden sein. {@code ParzellenBefehle.java} ist mit dem
     * zweiten Zug von Schritt 2 heraus - die groesste Sendeklasse des Projekts nennt keine
     * Farbe mehr, weil jeder ihrer Saetze in {@code sprache-vorlage.yml} steht. Mit
     * Schritt 3 ist {@code AnfragenBefehle.java} gefolgt: Rot, Grau, Gold und Gruen der
     * vier Teleportbefehle stehen jetzt unter {@code anfrage} in derselben Datei. Findet
     * diese Probe in einer der beiden wieder eine Farbe, ist ein Satz nicht umgezogen.
     *
     * <p>Mit Schritt 4 sind ZWEI Dateien auf einmal heraus: {@code SpielzeitBefehle.java}
     * und {@code Spielzeittext.java}. Die zweite war nie darin - sie nannte bis zum
     * 04.11.2026 ueberhaupt keine Farbe, weil der Sendeort grau faerbte; sie kam mit der
     * Naht dieses Schrittes kurz hinein und ging mit dem Umzug wieder heraus. Dass die
     * Anzeige der Spielzeit danach Einzug, Spaltenbreite UND Farbe aus
     * {@code sprache-vorlage.yml} holt, ist damit auf zwei Dateien gleichzeitig
     * festgenagelt.
     *
     * <p>Mit dem ersten Teil von Schritt 5 sind wieder ZWEI heraus: {@code Reise.java}
     * und {@code Aufwaermzeit.java}, also das REISEN selbst. Sie waren die zwei Dateien,
     * die kein Befehl sind und durch die trotzdem jeder Teleport laeuft - ihre Saetze
     * stehen jetzt unter {@code reise} und gelten damit fuer alle fuenf Befehle, die sie
     * ausloesen. Hier lag auch die laengste Strecke ohne jeden Zeugen: Bis zu diesem
     * Schritt nannte KEINE Probe des Projekts einen ihrer vierzehn Wortlaute, und einen
     * Stellvertreter gibt es fuer sie nicht ({@code Aufwaermzeit} braucht einen
     * {@code JavaPlugin}, und das ist eine KLASSE). Der Massstab war allein der
     * committete Stand.
     *
     * <p>Mit dem ZWEITEN Teil von Schritt 5 sind die letzten zwei Reisedateien heraus:
     * {@code WarpBefehle.java} und {@code RueckwegBefehle.java}, also die zwei BEFEHLE
     * des Reisens. Damit stehen von den sieben Saetzen dieser zwei Dateien auch der
     * ZEILENBAU und die beiden TRENNER der Weltenliste in
     * {@code sprache-vorlage.yml}: {@code warp.ziele} sind drei Chatzeilen in einem
     * Schluessel, {@code warp.kein-ziel} zwei. Diese zwei Dateien waren ausserdem die
     * letzte Strecke dieses Bereichs ohne jeden Zeugen - bis zu diesem Zug nannte KEINE
     * Probe des Projekts einen ihrer Wortlaute.
     *
     * <p><b>Der Import zaehlt mit, und das ist hier der Grund fuer eine zweite
     * Zeile:</b> Von den elf bzw. drei Nennungen in {@code Reise} und
     * {@code Aufwaermzeit} war je eine das
     * {@code import net.kyori.adventure.text.format.NamedTextColor;}, und dasselbe gilt
     * fuer die sieben bzw. zwei in {@code WarpBefehle} und {@code RueckwegBefehle}. Wer
     * alle Farben aus dem Rumpf nimmt, den Import aber stehen laesst, bleibt in dieser
     * Menge, und die Probe bleibt gruen - gestrichen werden durfte ein Name erst, als
     * auch sein Import weg war.
     *
     * <p>Dazu {@code Sprachstand.java}: Dort entsteht die Antwort auf
     * {@code /freimarken neuladen}, und das ist BETREIBERTEXT. Der bleibt nach
     * der Grenze dieses Umbaus im Programm, denn eine Diagnose darf nicht von der Datei
     * abhaengen, deren Zustand sie meldet. {@code Sprachstand.java} wird aus dieser Menge
     * also nie gestrichen.
     *
     * <p>Mit dem ersten Zug von Schritt 6 ist {@code Schutzwache.java} heraus - die
     * erste WACHE und damit der erste Text des Projekts, den ein Spieler liest, ohne
     * etwas getippt zu haben. Seine vier Wortlaute stehen jetzt unter
     * {@code wache.schutz}, und mit ihnen der erste Farbwechsel MITTEN in einem
     * Handbalken. {@code Schutztext.java} war dabei nie in dieser Menge: Die Naht
     * dieses Zuges kam schon ohne Farbe auf die Welt, weil der Umzug im selben Zug
     * folgte. Dass sie eine EIGENE Datei ist, war gemessen und keine Geschmacksfrage -
     * der Klasseninitialisierer der Wache fragt {@code Bukkit.server}, und eine Probe,
     * die eine reine Methode dort aufruft, stirbt im
     * {@code ExceptionInInitializerError}.
     *
     * <p>Mit dem zweiten Zug von Schritt 6 sind die letzten zwei Wachen heraus:
     * {@code Ankunftswache.java} und {@code Portalwache.java}. <b>Damit nennt keine der
     * drei Wachen mehr eine Farbe</b> - und was ein Spieler liest, ohne etwas getippt zu
     * haben, kommt vollstaendig aus der Datei. Dass {@code FreimarkenPlugin.java} weiter
     * Farbe nennt, ist kein Widerspruch dazu: Seine Spielersaetze sind mit
     * Bauschritt 7 umgezogen und mit dem Auszug am 06.11.2026 auch sein
     * Befehlsbaum - was dort noch Farbe nennt, ist Betreibertext und bleibt.
     * Die drei Saetze dieses Zuges stehen unter
     * {@code wache.ankunft} und {@code wache.portal}, und mit dem am Portal auch der
     * ZEILENBAU: Zwei Chatzeilen in einem Schluessel, getrennt von einer Umbruchmarke.
     * Von den je drei Nennungen in beiden Dateien war wieder je eine das
     * {@code import net.kyori.adventure.text.format.NamedTextColor;} - gestrichen
     * werden durfte ein Name erst, als auch sein Import weg war.
     *
     * <p>{@code FreimarkenPlugin.java} bleibt ebenfalls darin, und das ist ein Loch, das
     * offen bleibt - nur nicht unbewacht. Seine Betreiberzeilen muessen dort bleiben, also
     * faengt diese Probe einen dort neu geschriebenen Spielersatz nicht. Dafuer gibt es
     * die Tafel in {@link #jedeDateiSendetGenauSoOft}: ein Tor und kein Beweis.
     *
     * <p><b>Das Loch ist am 06.11.2026 kleiner geworden.</b> Der Befehlsbaum von
     * {@code /freimarken} steht seitdem in {@code BundBefehle.java}, und DIE Datei
     * ist nicht in dieser Menge - ein Farbname dort macht diese Probe sofort rot.
     * Im Plugin bleiben die Betreiberzeilen und die vier Verwaltungszweige, die sie
     * senden; was ein SPIELER liest, liegt nicht mehr dort.
     */
    private static final Set<String> FARBE_ERLAUBT = new TreeSet<>(List.of(
            "FreimarkenPlugin.java", "Sprachstand.java",
            // Die Farbwelt [21.11.2026]: Hier wird aus einer ZAHL der Datei eine Farbe,
            // und das ist genau EINE Stelle. Der Unterschied zu einem Farbcode im
            // Quelltext ist der ganze Punkt dieser Tafel: Dort stuende die Farbe eines
            // SATZES im Programm; hier steht der ausgelieferte Wert einer ROLLE, die der
            // Betreiber in der Sprachdatei ueberschreibt. Ohne eine solche Stelle gaebe
            // es keinen Weg von "#a5b4bf" zu einer Farbe.
            "Farbtafel.java"));

    /**
     * Wo ein Farbtag als ZEICHEN stehen darf - eine Datei, und dort ist er eine
     * Fehlermeldung.
     *
     * <p>{@code Sprachliste} zaehlt dem Betreiber auf, welche Tags er benutzen darf
     * ({@code <gray> <dark_gray> <white> ...}) und welche nicht ({@code <click>},
     * {@code <hover>}). Die stehen dort als Text fuer einen Menschen und gehen durch
     * keinen Satz. Jede zweite Datei in dieser Menge spleisst ein Tag in einen Wert.
     */
    private static final Set<String> FARBTAG_ERLAUBT = new TreeSet<>(List.of(
            "Sprachliste.java"));

    /**
     * Die Dateien, die noch senden duerfen.
     *
     * <p>Die elf Sender, dazu {@code Sprache.java} - das ist der EINE Ausgang nach
     * Adventure und soll senden. {@code Sprachstand.java} steht hier NICHT: Es baut die
     * Antwortzeilen und gibt sie zurueck, gesendet werden sie vom Aufrufer. Genau so ist
     * die Antwort ohne Server pruefbar.
     *
     * <p><b>Diese Menge ist NICHT dieselbe wie {@link #FARBE_ERLAUBT}, und sie kuerzt sich
     * auch nicht im selben Schritt.</b> {@code ParzellenBefehle.java} bleibt hier, obwohl
     * es keine Farbe mehr nennt: Der Zweig HOLT die Zeilen bei {@code Sprache} und schickt
     * sie selbst hinaus - 44 Mal, und diese Zahl steht seit dem 04.11.2026 festgenagelt in
     * {@link #SENDESTELLEN} und nicht mehr bloss in diesem Satz. Genau das ist gewollt,
     * denn die reine Methode, die die Zeilen baut, ist der Griff, an dem
     * {@code SendewegTest} sie prueft. Wer diese Zeile streicht, weil "die Datei ist doch
     * umgezogen", macht die Probe rot.
     *
     * <p>Seit Schritt 3 gilt dasselbe fuer {@code AnfragenBefehle.java}: Es ist aus
     * {@link #FARBE_ERLAUBT} heraus und bleibt hier, weil die vier Teleportbefehle ihre
     * Zeilen weiter selbst hinausschicken - 11 Mal, festgenagelt in
     * {@link #SENDESTELLEN}, und je Methode an einen festgenagelten Empfaenger
     * ({@link #SENDEPAARE_IN_ANFRAGENBEFEHLE}).
     *
     * <p>Mit Schritt 4 ebenso {@code SpielzeitBefehle.java}: aus {@link #FARBE_ERLAUBT}
     * heraus, hier geblieben. Seine Zahl in {@link #SENDESTELLEN} ist dabei GEMESSEN
     * gleich geblieben - vier vorher, vier nachher -, und das ist kein Zufall, sondern
     * eine Verschiebung: Die Ueberschrift und die Zeilenschleife in {@code sende} sind
     * dieselben zwei Stellen wie vorher, und die zwei einzeln gesendeten Absagen
     * (Konsole, abwesender Spieler) sind zwei Aufrufe reiner Methoden mit eigenem
     * {@code forEach} geworden. Bleibt die Zahl beim naechsten Umbau gleich, obwohl eine
     * Stelle wegfaellt, ist eine andere hinzugekommen - genau dafuer steht sie da.
     *
     * <p>Dass diese Zahl die Verschiebung UEBERLEBT hat, ist aber auch ihre Grenze: Eine
     * Vier bleibt eine Vier, wenn der Zweig statt der reinen Methode seinen eigenen Satz
     * sendet. Was WELCHE Methode der Zweig ruft, nagelt darum
     * {@link #AUFRUFE_IN_SPIELZEITBEFEHLE} fest, und fuer die Zeilen der Anzeige
     * {@link #AUFRUFE_VON_SPIELZEITTEXT}.
     */
    // Die Verdienstwache steht hier mit Absicht NICHT: Sie sendet ueber
    // Sprache.sendeHandbalken und damit nicht selbst - jene Methode hatte bis Teil E
    // keinen einzigen Aufrufer und zaehlt in Sprache.java mit. Wer sie eines Tages durch
    // ein eigenes sendActionBar ersetzt, wird von dieser Tafel gefragt, warum.
    private static final Set<String> SENDEN_ERLAUBT = new TreeSet<>(List.of(
            "AnfragenBefehle.java",
            // Das Anmeldeformular [21.11.2026]: EINE Sendestelle fuer den
            // Chatweg - dieselben Zeilen, die ins Fenster gegangen waeren, plus
            // den Hinweis, wie man ohne Fenster zustimmt.
            "Anmeldeformular.java",
            "Ankunftsschutz.java", "Ankunftswache.java", "Aufwaermzeit.java",
            "BerufeBefehle.java",
            // Die Berufsfaehigkeiten [J2]: EIN sende() fuer Geste und Befehl - beide gehen
            // durch Faehigkeiten.aktiviere.
            "Faehigkeiten.java",
            // Der Farmschutz [R49 Bahn C]: EIN sende() in melde - jede Wache gibt ihren
            // Satz dort hinein (Handbalken ueber sendActionBar daneben).
            "Farmschutz.java",
            // Die Ueberfaelle [R49 G]: EIN sende() in der Ueberfallwache.
            "Ueberfallwache.java",
            // Die Festansage [E18]: Beginn und Ende des Stadtfests an alle, EIN sende().
            "Festansage.java",
            // Der Hinweis an den Stadtbesitzer [Abschluss 34]: EIN Sendeweg (liefere) fuer
            // sofort und beim Beitritt.
            "Festhinweis.java",
            // Der Verfallslauf [Teil E5]: Er warnt den Stadtbesitzer beim Beitritt und
            // meldet ihm die Wiederbelebung. Eine Durchsage, die am Beitritt haengt,
            // weil ein abwesender Besitzer sonst nie erfaehrt, dass seine Stadt
            // ablaeuft.
            "Umbenennbefehl.java",
            "Verfallslauf.java",
            // [E43n] Der Verteiler: EIN sendMessage - die klickbare Liste nach dem Rechtsklick.
            "Verteiler.java",
            // F28: /freimarken vorgaben - EIN sende() fuer zeigen, ok und "nicht bereit".
            "Vorgabeabgleich.java",
            // Die taegliche Ladengebuehr [Teil E6]: EINE Sendestelle - die Zeile an
            // den Haendler, dessen Laden sie gekostet hat. Dass die Ware noch in der
            // Kiste liegt, erfaehrt er nur hier.
            "Ladengebuehrlauf.java",
            // Und der Besuchsstempel [Teil E5]: EINE Sendestelle - dass eine verfallene
            // Stadt wieder aufgewacht ist, oder (einmal am Tag) dass sie es gerade nicht
            // kann [37d]. Das Stempeln selbst sendet nie; es faellt 1.440 Mal am Tag.
            "Besuchslauf.java",
            // Der Wochenbeste Bezwinger [B48]: EINE Sendestelle - Ansage an alle, Zeile an ihn.
            "Bezwingertakt.java",
            // Das Blockbuch: EINE Sendestelle fuer beide Zweige und jede Absage. Sie
            // antwortet dem SENDER und nicht dem Executor - bei
            // /execute as <spieler> run freimarken blockbuch schaut der Spieler den
            // Block an, lesen will es der, der getippt hat.
            "BlockBefehle.java",
            "Bodennachzug.java",
            "Bonuswache.java",
            // Drachenfluege [E40, Merge 40]: Flug (Start, Landung, Notlandung, Stoerung,
            // Absage) und das Ortsmenue.
            "Drachenflug.java", "Drachenmenue.java",
            // Gegner [Q45]: Ankuendigung, Sieg, Rueckzug, Leine, Netz, Lockmittel - alle
            // durch dasselbe private sende().
            "Gegnerwache.java",
            // [R61b] Heimreise, zufaelliges Feld, "Weit hinaus".
            "Grundwahl.java", "Weitreise.java",
            // /lockmittel [Q45 G3]: Preisliste und Kauf - durch ein privates sende().
            "LockmittelBefehle.java",
            // /ueberfall [R49b G49b]: die Seite im Chat - durch ein privates sende().
            "UeberfallBefehle.java",
            // [R56 J56] Die Auskunft: Befehl (Absage ohne Einrichtung) und Zustellung.
            "KiFrageBefehle.java",
            "Kiauskunft.java",
            // [24.12.2026] Die Nachricht zum Shop-Kauf: Zustellung und Konsole.
            "Geschenkbote.java",
            // [27.12.2026] /bugreport und der Rueckweg der Antwort: je EINE Sendestelle.
            "FehlerBefehle.java", "Fehlerbote.java",
            // [V45] /hochwald.
            "HochwaldBefehle.java",
            "BundBefehle.java", "LadenBefehle.java", "FreistadtBefehle.java",
            "FreimarkenPlugin.java", "MarktBefehle.java",
            // Teil C: die zwei Beitrittszeilen und die Zeilen des taeglichen
            // Laufs - alle durch dasselbe private sende().
            "Mietwache.java",
            "Ortsmenues.java",
            "ParzellenBefehle.java",
            // /portal [25.11.2026]: EINE Sendestelle fuer jede Antwort, dazu die
            // Konsolenabsage - jene kann nicht durch sende() laufen, weil es dort
            // keinen Player gibt. Dieselben zwei wie bei EinsichtBefehle.
            "PortalBefehle.java", "Portalwache.java",
            // /hilfe [21.11.2026]: EINE Sendestelle fuer die ganze Liste - sie geht
            // als Liste von Zeilen heraus, nicht Zeile fuer Zeile.
            "HilfeBefehle.java",
            // /regeln [21.11.2026]: EINE Sendestelle, und sie bedient BEIDE Wege - den
            // Chatzweig und den Rueckfall, wenn das Fenster nicht aufgeht. Das FENSTER
            // selbst sendet nichts: Was darin steht, ist kein Chat.
            "RegelnBefehle.java",
            // /menu [21.11.2026]: EINE Sendestelle fuer die zwei Absagen. Das MENUE
            // selbst sendet nichts - es oeffnet ein Inventar, und was darin steht, ist
            // kein Chat.
            "MenueBefehle.java",
            // Die Mitgliedsrechte [08.12.2026, Teil 8 M1, Bahn C]: EINE Sendestelle fuer
            // jede Antwort des Konsolenzweigs, auch "nicht bereit" - Klartext ohne Farbe.
            "Mitgliedskonsole.java",
            // Teil 8 M2: Ablauf und Erinnerung an den Spieler.
            "Mitgliederstand.java",
            // C5: der Sager des Stallmenues (Absagen, gekauft, aufgewertet, fern).
            "Stallmenue.java",
            // A6: der Sager des Wappenmenues (Absagen, eingetragen, fern).
            "Wappenmenue.java",
            // A9: der Sager des Auftragsbretts (Absagen, geliefert, eingestellt, fern).
            "Auftragmenue.java",
            // A14: /auftrag - das Team-Werkzeug (streitfaelle, entscheiden).
            "AuftragBefehle.java",
            // A31: /vorrat und der Sager des Vorratsmenues (Stoerung).
            "VorratBefehle.java",
            // H44b: /auktion und der Sager des Auktionsmenues (Stoerung).
            "AuktionBefehle.java", "Auktionmenue.java",
            // A39: /buendnis - Antworten, Einladung und Buendnis-Chat.
            "BuendnisBefehle.java",
            "Vorratmenue.java",
            // E12: der Sager des Stadtmenues (Antworten der Nahten, Absagen).
            "Stadtmenue.java",
            "Rangwache.java",
            // Die Rundgangswache [21.11.2026]: EINE Sendestelle - was ein
            // Spieler beim ERSTEN Betreten einer Station liest. Beim zweiten
            // schweigt sie, und das ist der haeufigste Fall.
            "Rundgangswache.java",
            // Die Fundstuecke [05.12.2026]: je EINE Sendestelle - die Fundmeldung der
            // Wache und jede Antwort von /funde.
            "Fundwache.java", "FundBefehle.java",
            // Die Schnitzeljagd [06.12.2026]: je EINE Sendestelle - die Antworten von /jagd
            // und die Meldung der Wache beim Klick auf Startschild oder Station.
            "JagdBefehle.java", "Jagdwache.java",
            // Die Rennen [05.12.2026]: der Befehl, die Leitung (Chat UND Handbalken) und die
            // Ansagen des Takts - je Weg EINE Sendestelle.
            "RennBefehle.java", "Rennleitung.java", "Renntakt.java",
            // /rundgang [05.12.2026]: EINE Sendestelle fuer Stand, aus, an und neu. Die
            // Fuehrung selbst sendet keine Zeile - Spur und Anzeige gehen durch ihre Hand.
            "RundgangBefehle.java",
            // /rang [20.11.2026]: EINE Sendestelle fuer beide Zweige und jede Absage.
            "RangBefehle.java",
            "Reise.java", "RueckrollBefehle.java", "RueckwegBefehle.java", "Schutzwache.java",
            // Plan 7.4: die Zeilen des Anlegens und die Handbalken des Schutzes -
            // zwei Wege, weil Chat und Handbalken zwei verschiedene Aufrufe sind.
            "Shopwache.java",
            // Plan 7.4, der HANDEL: ein sendActionBar im Klickzweig. Ein Handel
            // redet nie im Chat - ein Spieler, der zwanzig Stapel kauft, klickt
            // zwanzigmal, und zwanzig Chatzeilen waeren ein Regen.
            "Shopklick.java",
            // /shop: EINE Sendestelle fuer vier Zweige und alle ihre Absagen.
            "ShopBefehle.java",
            // Die Shopbesitzer-Meldung [K44 Nacharbeit]: EIN sendMessage fuer die
            // Sammelzeilen; SOFORT geht ueber Sprache.sende und zaehlt dort.
            "Shopmeldung.java",
            // Plan 7.2, die Freie Truhe: EINE Sendestelle fuer Oeffnen, Abweisen und
            // Abrechnen. Sie redet im CHAT und nicht im Handbalken, anders als der
            // Handel - eine Rueckgabe ueber dem Tagesdeckel muss lesbar bleiben,
            // nachdem die Kiste zu ist.
            "Truhenwache.java",
            // Die Einrichtung der Stadt [11.11.2026]: EIN Handbalken, wenn eine Kiste
            // zubleibt, die niemandem gehoert.
            "Einrichtungswache.java",
            // Der Stadtfrieden [06.12.2026]: EIN gedrosselter Handbalken fuer jede Sperre.
            "Stadtfrieden.java",
            // /zuhause und die eigenen Warps [07.12.2026]: EIN sende() fuer alle Saetze,
            // dazu die Freistadt-Absage aus WarpBefehle.
            "HeimatBefehle.java",
            "SpielzeitBefehle.java", "Sprache.java", "WarpBefehle.java",
            // /weg [06.12.2026]: EINE Sendestelle fuer Liste, Ziel und aus - und die
            // Fuehrung meldet die Ankunft, ihre einzige Zeile (der Rest geht durch die Hand).
            "WegBefehle.java", "Wegfuehrung.java",
            // Die Werkstatt [07.12.2026]: EIN gedrosselter Handbalken je Spieler und Satz.
            "Werkstattwache.java",
            // Der Vermesserstab [08.12.2026, J6]: EIN Handbalken je Messung (wem der Grund
            // gehoert) - dieselben Saetze wie die Schutzwache.
            "Werkzeughand.java",
            // Schritt 10: der Befehl der Meerinseln. EINE Sendestelle, wie bei
            // /freistadt - jeder Zweig geht durch sende().
            // /werbung [07.12.2026, C4]: eine Sendestelle fuer die Befehle.
            "WerbungBefehle.java",
            "WerderBefehle.java",
            // Schritt 11: /wolke - eine Sendestelle, dieselbe Bauart wie /werder.
            "WolkeBefehle.java",
            // [D40] Werbebremse, Zweitkonten-Hinweis und /zweitkonten.
            "Adresswache.java",
            "Zweitkontenwache.java",
            "ZweitkontenBefehle.java",
            // Schritt 14: /lotterie - EINE Sendestelle, wie /werder und /wolke. Jeder
            // Zweig geht durch sende(), auch die Absage an die Konsole.
            "LotterieBefehle.java",
            // Schritt 14: der Angelwettbewerb. ZWEI Dateien, und die zweite ist eine
            // WACHE - die erste im Haus, die sendet. Sie muss es: Die Ansage, dass ein
            // Fenster aufgeht, und die Siegerliste am Ende gehen an alle, und sie
            // entstehen im Takt und nicht auf einen Befehl. Beide haben EINE
            // Sendestelle.
            "WettbewerbBefehle.java", "Wettbewerbswache.java",
            "TerminBefehle.java", "Terminwache.java", "ChronikBefehle.java",
            // Schritt 16a Teil A: /team - EINE Sendestelle, wie /werder, /wolke und
            // /lotterie. Jeder der fuenf Zweige geht durch sende(), auch die
            // Absagen.
            "TeamBefehle.java",
            // Schritt 16a Teil C: /melden, /meldung und die Meldewache. DREI
            // Dateien, und die dritte ist eine WACHE - sie liefert die Antworten
            // beim Beitritt aus, denn eine Zeile an einen Abwesenden geht an
            // niemanden. Alle drei haben EINE Sendestelle.
            "MeldeBefehle.java", "MeldungBefehle.java", "Meldewache.java",
            // Schritt 16a Teil B: /strafe samt /bannliste und die Strafwache. Die
            // WACHE sendet an zwei Stellen - die Zeile an den Stummgeschalteten und
            // die an den, dessen Fluesterbefehl gesperrt ist. Die Zeile an der TUER
            // sendet sie nicht: Dort geht sie ueber disallow, denn der Spieler ist
            // noch nicht im Spiel.
            "StrafBefehle.java", "Strafwache.java",
            // Schritt 16a Teil D: /einsehen und seine Wache. Die Wache hat
            // EINE Sendestelle, und sie ist die Zusage des Teils: "hinsehen
            // duerfen, anfassen nicht" muss man LESEN koennen.
            "EinsichtBefehle.java", "Einsichtswache.java",
            // Schritt 17: /verknuepfen. EINE Sendestelle - die Antwort mit dem
            // Code und die Absage an die Konsole laufen beide durch sende().
            "VerknuepfBefehle.java",
            // Plan 12b.7: /gutschein. EINE Sendestelle - die Antwort jeder Lage und
            // die Absage an die Konsole laufen durch sende().
            "GutscheinBefehle.java",
            // Punkt 33 der Shop-Sichtung: ein Code im Chat. EINE Sendestelle - der
            // Satz an den, der ihn getippt hat, und an niemanden sonst.
            "Gutscheinwache.java",
            // Die Grundsteuer beim Einloggen [06.12.2026, B1].
            "Steuerwache.java",
            // /steuer [07.12.2026]: EINE Sendestelle fuer Stand und zahlen.
            "SteuerBefehle.java",
            // /bankfach [07.12.2026, C3]: eine Sendestelle fuer die Befehle, eine fuer die
            // Wache beim Beitritt (Raeumung und offene Miete).
            "BankfachBefehle.java",
            "Bankfachfenster.java",
            // /haus [08.12.2026, B2]: Befehle und Meldungen an den Anwesenden.
            "HausBefehle.java",
            // Das Hausmenue [09.12.2026, B5]: EINE Sendestelle (Absage, getane Tat).
            "Hausseiten.java",
            // Die Gedenk-Seiten [09.12.2026, D12]: EINE Sendestelle (Antwort, Grund).
            "Gedenkseiten.java",
            // Der Innenausbau [09.12.2026, B9]: EINE, die Absage an der Shulkerkiste.
            "Ausbauwache.java",
            // /pferd [09.12.2026, C8]: rufen, heim und die Zeile ohne Zusatz - an den Tipper.
            "PferdBefehle.java",
            // /heirat [11.12.2026, B39]: die Antworten an den Tipper, an den Partner und beim
            // Beitritt; das Pfarrer-Menue seine Stoerung.
            "HeiratBefehle.java",
            "Trauungmenue.java",
            // /mitglied [C12]: die Antworten an den Tipper, die Absage an die Konsole.
            "MitgliedBefehle.java",
            // /spenden und /bundesprojekt [07.12.2026]: EINE Sendestelle fuer Antworten,
            // Ansagen und erstattete Spenden.
            "SpendenBefehle.java",
            // /schmied und die Theke [07.12.2026, C2]: EINE Sendestelle fuer Karte und
            // Antworten.
            "SchmiedBefehle.java"));

    /**
     * Wo ein Satz aus Text werden darf - zwei Dateien, und das ist der ganze Weg
     * nach Adventure.
     *
     * <p>{@code Sprache} baut die Saetze der Aufzaehlungen, {@code Sprachliste} die
     * Klagen ueber eine kaputte {@code sprache.yml}. Jede dritte Datei in dieser Menge
     * schreibt einen Satz selbst - siehe das Javadoc von {@link #MINIMESSAGE_LESEN}.
     */
    private static final Set<String> MINIMESSAGE_ERLAUBT = new TreeSet<>(List.of(
            // Die Farbwelt [21.11.2026]: Die Farbtafel BAUT den Leser - sie liest keinen
            // Satz. Dass sie trotzdem hier steht, liegt am Muster: "MiniMessage" trifft
            // auch den Bauer. Die Datei auszunehmen waere der falsche Weg (eine
            // ausgenommene Datei ist fuer immer blind), und ein engeres Muster waere eine
            // zweite Abschrift der Frage.
            "Farbtafel.java",
            "Sprache.java",
            "Sprachliste.java"));

    /**
     * Wie oft JEDE sendende Datei sendet - nachgezaehlt, nicht geschaetzt.
     *
     * <p>Diese Tafel ist der Nagel unter {@link #SENDEN_ERLAUBT}. Die Menge sagt, WO
     * gesendet werden darf; erst die Zahl sagt, WIE OFT. Ohne sie blieb alles gruen, als
     * ein {@code .forEach(spieler::sendMessage)} in {@code ParzellenBefehle} zu einem
     * leeren {@code .forEach(zeile -> { })} wurde - ein Spieler tippt {@code /mark} und
     * liest GAR NICHTS. Und ebenso, als eine Sendung verdoppelt war und der Spieler
     * "Parzelle 3/-4 ist wieder frei." zweimal las.
     *
     * <p>Die Zahl ist fuer jeden Bauschritt eine SICHTBARE Entscheidung: Wer eine
     * Sendestelle hinzufuegt, hebt sie; wer einen Zweig auf {@code Sprache.sende}
     * umstellt, senkt sie. Beides soll man im Diff sehen.
     *
     * <p>{@code FreimarkenPlugin} stand hier schon allein (39 vor dem 04.11.2026, 40
     * danach: dazu kam die Zeile, die den Sprachteil der Antwort auf
     * {@code /freimarken neuladen} hinausschickt). Dass die groesste Sendeklasse des
     * Projekts keinen solchen Nagel hatte, war das Loch.
     *
     * <p>{@code AnfragenBefehle} stand bis Schritt 3 auf 13 und steht jetzt auf 11: Die
     * dreizehn handgeschriebenen Sendestellen sind elf Aufrufe reiner Methoden geworden.
     * Elf und nicht dreizehn, weil zwei Paare desselben Empfaengers in je EINE Methode
     * gefallen sind: Der Angefragte bekommt Frage und Hinweis jetzt aus einer Liste mit
     * zwei Zeilen, und das {@code if/else} ueber die zwei Quittungen an den Fragenden
     * ist eine Methode mit zwei Rueckgaben. Die Datei sendet weiter selbst, darum bleibt
     * sie in {@link #SENDEN_ERLAUBT} - WER was bekommt, nagelt
     * {@link #SENDEPAARE_IN_ANFRAGENBEFEHLE} fest.
     *
     * <p><b>{@code Reise} (7) und {@code Aufwaermzeit} (2) sind beim ersten Teil von
     * Schritt 5 GEMESSEN gleich geblieben</b>, und das ist der ganze Grund, warum dieser
     * Schritt sechs neue Tafeln braucht. Die neun handgeschriebenen Sendestellen sind
     * neun Aufrufe reiner Methoden geworden, einer je Stelle - keine ist weggefallen und
     * keine hinzugekommen. Eine Sieben bleibt aber eine Sieben, wenn ein Zweig die
     * falsche Methode waehlt oder seinen Satz wieder selbst schreibt.
     *
     * <p>Welcher ZWEIG welchen Sendeweg ruft, nagelt {@link #ZWEIGPAARE_IN_REISE} fest -
     * und diese Tafel war ein Nachzug, weil die Aufzaehlung hier den Fall "ein Zweig
     * waehlt die falsche Methode" zu decken BEHAUPTETE und ihn nicht deckte. Welche
     * Wache welches Hindernis waehlt, nagelt {@link #HINDERNISPAARE_IN_REISE} fest;
     * welches Ereignis welchen Abbruchgrund, {@link #ABBRUCHPAARE_IN_AUFWAERMZEIT}; und
     * wie oft jede Methode der Naht gerufen wird, {@link #AUFRUFE_IN_REISE} und
     * {@link #AUFRUFE_IN_AUFWAERMZEIT}.
     *
     * <p><b>{@code WarpBefehle} ist beim zweiten Teil von Schritt 5 von 6 auf 3
     * gefallen</b>, und das ist die Gegenprobe zum Absatz darueber: Hier war die Zahl
     * wirklich zu senken. Drei der sechs handgeschriebenen Sendungen waren die
     * Ueberschrift, die Liste und der Hinweis des nackten {@code /warp} - sie gehen immer
     * zusammen hinaus und sind EIN Satz mit zwei Umbruchmarken geworden; zwei weitere
     * waren die rote Absage und die graue Liste darunter, ebenfalls immer zusammen.
     * {@code RueckwegBefehle} bleibt dabei auf 1: Es hatte nur eine Sendung und hat sie
     * noch.
     *
     * <p><b>Mit Schritt 9 steht sie wieder auf 6, und der Weg dorthin war ein Fehler:</b>
     * Die drei Zweige in die Freistaedte brachten je eine Sendung mit - und zwar genau
     * die Art, vor der der Absatz darueber warnt, naemlich einen Satz, der aus dem
     * Zeilenbau heraus und ins Programm zurueckgewandert war. Einer davon warf im
     * Betrieb, weil sein Satz eine Umbruchmarke traegt. Heute gehen alle sechs ueber die
     * Naht; was die Zahl allein nicht mehr sagt, sagt {@link #AUFRUFE_IN_WARPBEFEHLE}.
     *
     * <p><b>{@code Schutzwache} ist im ersten Zug von Schritt 6 gemessen bei 1
     * geblieben</b>, und diese Eins ist der Grund fuer {@link #WACHENPAARE_IN_SCHUTZWACHE}:
     * Die Wache holt ihren Handbalken jetzt bei {@link Sprache#eineZeile}, schickt
     * ihn aber weiter selbst hinaus. Vier Wortlaute hinter einer Zahl heisst, dass
     * diese Tafel ueber den Umzug gar nichts sagt. {@code Schutztext.java} steht
     * hier NICHT: Es baut die Zeile und gibt sie zurueck, gesendet wird sie vom
     * Aufrufer - genau so ist sie ohne Server pruefbar.
     *
     * <p><b>Der zweite Zug von Schritt 6 hat die zwei Zahlen VERSCHIEDEN bewegt, und
     * das ist dieselbe Entscheidung, nur zweimal anders ausgefallen.</b>
     * {@code Portalwache} ist von 2 auf 1 gefallen: Die rote Absage und der graue Weg
     * darunter gehen immer zusammen hinaus - zwischen den zwei Sendungen steht kein
     * {@code if}, kein {@code return} und keine Schleife, die Abklingzeit wird EINMAL
     * davor gefragt. Sie sind EIN Satz mit einer Umbruchmarke geworden, dieselbe
     * Senkung wie bei {@code warp.kein-ziel}. {@code Ankunftswache} ist dagegen bei 2
     * geblieben: Ihre zwei Saetze haengen an zwei verschiedenen Ereignissen - einem
     * gesetzten Spawnpunkt und einer betretenen Abenteuerwelt - und gehen nie zusammen
     * hinaus. Wer die Eins am Portal wieder steigen sieht, sieht einen Satz, der aus
     * dem Zeilenbau der Datei heraus und in das Programm zurueckgewandert ist; und
     * dass die Zwei der Ankunftswache nichts darueber sagt, WELCHES Ereignis welchen
     * Satz waehlt, ist der Grund fuer {@link #SENDEPAARE_IN_ANKUNFTSWACHE}.
     */
    private static final Map<String, Integer> SENDESTELLEN = Map.ofEntries(
            Map.entry("AnfragenBefehle.java", 12),
            Map.entry("Anmeldeformular.java", 1),
            // [R61a] EINS: die Absage an den, der aus dem Ankunftshaus hinaus Lava giesst,
            // zuendet oder ein Bett sprengt - alle drei durch hinausVerboten.
            Map.entry("Ankunftsschutz.java", 1),
            Map.entry("Ankunftswache.java", 3),
            Map.entry("Aufwaermzeit.java", 2),
            // EINS, und das ist eine Entscheidung: Alle fuenf Zweige von /beruf laufen
            // durch denselben Sendeweg. Der Listenzweig sendete anfangs selbst - dann
            // stuende hier eine Zwei, und eine zweite Stelle koennte wegfallen, ohne dass
            // die Zahl faellt.
            Map.entry("BerufeBefehle.java", 1),
            // Faehigkeiten [J2]: alle Saetze durch EIN privates sende().
            Map.entry("Faehigkeiten.java", 1),
            // Farmschutz [R49 Bahn C]: EIN sende() in melde.
            Map.entry("Farmschutz.java", 1),
            // Die Ueberfaelle [R49 G]: EIN privates sende() fuer Absage, Flasche, Wellen,
            // Sieg, Niederlage und Titel.
            Map.entry("Ueberfallwache.java", 1),
            // Die Festansage [E18]: EIN sende() fuer Beginn und Ende.
            Map.entry("Festansage.java", 1),
            // Der Hinweis an den Stadtbesitzer [Abschluss 34]: EIN sendMessage in liefere.
            Map.entry("Festhinweis.java", 1),
            // EINE Sendestelle fuer alle vier Zweige von /shop und jede ihrer Absagen:
            // alles geht durch dasselbe private sende(). Eine Zwei hiesse, dass ein
            // Zweig sich einen eigenen Weg gebaut hat - und der waere der erste, dessen
            // Zeilen keine Bildtafel haelt.
            //
            // Die Zahl ist dabei nur die halbe Zusage: Sie sagt nichts darueber, WAS
            // gesendet wird. Den Treffertext halten die Bildtafel und die Zweigproben.
            Map.entry("ShopBefehle.java", 1),
            // EINE Sendestelle fuer BEIDE Zweige des Blockbuchs und fuer jede seiner
            // sieben Absagen: alles geht durch dasselbe private sende(). Eine Zwei
            // hiesse, dass ein Zweig sich einen eigenen Weg gebaut hat - und der waere
            // der erste, dessen Zeilen keine Bildtafel haelt.
            //
            // Geantwortet wird darin dem SENDER und nicht dem Executor: Bei
            // /execute as <spieler> run freimarken blockbuch schaut der Spieler den
            // Block an, lesen will es der, der getippt hat.
            Map.entry("BlockBefehle.java", 1),
            Map.entry("Bodennachzug.java", 1),
            // Teil H: EINE Sendestelle - die Nachricht ueber den gezahlten Bonus.
            Map.entry("Bonuswache.java", 1),
            // Drachenfluege [E40, Merge 40].
            Map.entry("Drachenflug.java", 5),
            Map.entry("Drachenmenue.java", 1),
            // Gegner [Q45]: EINE Sendestelle (sende).
            Map.entry("Gegnerwache.java", 1),
            Map.entry("LockmittelBefehle.java", 1),
            Map.entry("UeberfallBefehle.java", 1),
            // [R56 J56] Je EINE Sendestelle: die Absage "geschlossen" ohne Auskunft und
            // die eine Stelle der Auskunft (Spieler und Konsole).
            Map.entry("KiFrageBefehle.java", 1),
            Map.entry("Kiauskunft.java", 1),
            // [24.12.2026] EINE Sendestelle (Empfaenger und Konsole).
            Map.entry("Geschenkbote.java", 1),
            Map.entry("FehlerBefehle.java", 1),
            Map.entry("Fehlerbote.java", 1),
            // E37 [11.12.2026]: die dritte - /freimarken farben sendet die Palette.
            Map.entry("BundBefehle.java", 3),
            // 44 + 6 fuer besitzzweig() [22.11.2026] + 14 fuer den Altfurtzweig
            // [23.11.2026]: 6 fuer die Benutzung von /freimarken altfurt und 8
            // fuer die Antwort auf sichern - zwei Absagen, Kopf, unbekannter
            // Name, Gesichertes, je ein Schon-da, je eine Klage, "nichts zu tun".
            // + 5 fuer den Freischaltzweig [Plan 12b.7]: die zwei Zeilen der
            // Antwort an den Manager (fester Kopf, Erklaerung), die Stoerung, die
            // Benutzung und die Absage an jeden, der nicht die Konsole ist.
            // + 1 [Kosmetik, R1]: die Zeile "Zu n Muenzhausposten gibt es kein Wort" an
            // den, der neu geladen hat (nennePostenOhneWort, beim Start an niemanden).
            // + 1 [Kosmetik, K5]: die Zeilen ueber verwaiste Auswahlen an den, der neu
            // geladen hat (nenneVerwaisteKosmetik, beim Start an niemanden).
            // + 1 [F5]: die Antwort des Team-Zweigs /freimarken werkzeug (Betreibertext).
            // + 2 [A9]: Auftragsbrett - der Bote an den anwesenden Geber und die Zeile
            // beim Ablauf.
            // + 1 [B9]: der Satz "Rueckbau fertig" an den anwesenden Mieter; - 1 [B13]: er
            // sendet jetzt ueber HausBefehle.rueckbauFertig (dort sende()).
            // + 1 [C9]: der Satz an den Besitzer, wenn sein Pferd stirbt (verletzt).
            Map.entry("FreimarkenPlugin.java", 78),
            // EINE Sendestelle, und das BLEIBT so, obwohl Teil B drei Taten dazugebracht
            // hat: Alle vier Zweige von /laden laufen durch dasselbe sende(). Eine Zwei
            // hiesse, dass ein Zweig sich einen eigenen Weg gebaut hat - und der waere
            // der erste, dessen Zeilen keine Tafel haelt.
            Map.entry("LadenBefehle.java", 1),
            Map.entry("FreistadtBefehle.java", 1),
            // ZWEI: die Zeile fuer die Konsole (sie hat keine Hand und steht in keiner
            // Welt) und der eine Sendeweg fuer alle Spielerzeilen. Eine Zahl weniger
            // hiesse, dass ein Zweig von /markt stumm bleibt; eine mehr, dass neben
            // Markttext eine zweite Sendestelle gebaut wurde.
            Map.entry("MarktBefehle.java", 5),
            // Teil C: EINE Stelle fuer drei Zweige - Beitritt (zweimal) und Takt gehen
            // alle durch dasselbe private sende(). Haette jeder Zweig sein eigenes,
            // stuende hier eine 3, und eine verlorene Sendung waere nicht zu sehen.
            Map.entry("Mietwache.java", 1),
            Map.entry("Ortsmenues.java", 2),
            // ZWEI im Verfallslauf [Teil E5]: die Warnung beim Beitritt und - ueber
            // denselben forEach - die Meldung, dass die Stadt verfallen IST. Beide
            // gehen durch Freistadttext.verfallszeilen, aber die Stelle zaehlt, nicht
            // der Satz.
            Map.entry("Umbenennbefehl.java", 1),
            Map.entry("Verfallslauf.java", 1),
            // [E43n] Der Verteiler: die klickbare Liste nach dem Rechtsklick.
            Map.entry("Verteiler.java", 1),
            // F28: /freimarken vorgaben - EIN sende() fuer zeigen, ok und "nicht bereit".
            Map.entry("Vorgabeabgleich.java", 1),
            // EINS im Besuchsstempel: die Wiederbelebung. Das Stempeln sendet nie.
            Map.entry("Besuchslauf.java", 1),
            Map.entry("Bezwingertakt.java", 1),
            // EINS im Tageslauf der Ladengebuehr: die Zeile an den Haendler. Das
            // ZAHLEN sendet nie - es faellt taeglich und waere eine Durchsage ohne
            // Anlass.
            Map.entry("Ladengebuehrlauf.java", 1),
            // 47 -> 51 mit dem Muenzhaus [Teil G]: die Tafel, der Goldverlauf, die
            // Rueckfrage und der Kauf. 51 -> 55 mit der Kosmetik [K4]: der Kauf mit der
            // Stadt, die Kosmetiktafel, das Anlegen und das Ablegen.
            // 57 -> 58 mit der Parzelle des Ankunftshauses in info [R61a].
            // 58 -> 59: die Heimreise ohne Reise ist "gestoert" [R61b].
            Map.entry("ParzellenBefehle.java", 59),
            // [R61b] Die Grundwahl: ihre Saetze, die anklickbare Zeile, das Reiserecht.
            Map.entry("Grundwahl.java", 3),
            Map.entry("Weitreise.java", 1),
            Map.entry("Portalwache.java", 1),
            Map.entry("HilfeBefehle.java", 1),
            Map.entry("MenueBefehle.java", 1),
            Map.entry("RegelnBefehle.java", 1),
            Map.entry("Rangwache.java", 1),
            Map.entry("Rundgangswache.java", 1),
            Map.entry("Fundwache.java", 1),
            Map.entry("FundBefehle.java", 1),
            Map.entry("JagdBefehle.java", 1),
            Map.entry("Jagdwache.java", 1),
            // Die Rennleitung sendet Chatzeilen und den Handbalken - zwei Wege, je einer.
            Map.entry("RennBefehle.java", 1),
            Map.entry("Rennleitung.java", 2),
            Map.entry("Renntakt.java", 1),
            Map.entry("RundgangBefehle.java", 1),
            // /rang: beide Zweige, die Absage an die Konsole, die Stoerung und "keine
            // Raenge" gehen durch dasselbe private sende(). Eine Zwei hier heisst, dass
            // sich ein Zweig seinen eigenen Weg gebaut hat.
            Map.entry("RangBefehle.java", 1),
            // + 2 [R53]: der Satz zum eigenen Pferd VOR der Wartezeit (kommt mit / bleibt im
            // Stall) und der Bescheid nach dem Sprung, wenn es nicht wiederkam.
            Map.entry("Reise.java", 15),
            // Der RUECKWEG des Blockbuchs: EINE Sendestelle, und das ist die
            // Entscheidung dieses Zweiges. Elf Absagen und zwei Ergebniszeilen gehen
            // alle durch dasselbe private sende() - eine Zwei hier heisst, dass sich
            // ein Zweig seinen eigenen Weg an den Sender gebaut hat.
            Map.entry("RueckrollBefehle.java", 1),
            Map.entry("RueckwegBefehle.java", 1),
            Map.entry("Schutzwache.java", 1),
            // Plan 7.4: ZWEI, und beide sind eine Entscheidung. Die erste ist das private
            // sende() fuer alle Chatzeilen - Anlegen, Abbauen und jede Absage laufen
            // durch dieselbe Stelle, so wie bei LadenBefehle und Mietwache. Die zweite
            // ist sendActionBar in melde(), und sie MUSS getrennt sein: Ein Handbalken
            // nimmt ein Component und keine Liste, und er geht durch die Drossel.
            // Eine Drei hiesse, dass ein Zweig sich einen eigenen Weg gebaut hat.
            Map.entry("Shopwache.java", 2),
            // Plan 7.4, der HANDEL: EINE Sendestelle, und sie ist ein
            // sendActionBar. Eine Zwei hiesse, dass der Handel sich einen Weg in
            // den Chat gebaut hat - und damit die Entscheidung umgedreht, dass ein
            // Klick im Handbalken antwortet.
            Map.entry("Shopklick.java", 1),
            // Die Shopbesitzer-Meldung [K44 Nacharbeit]: EIN sendMessage (Sammelzeilen).
            Map.entry("Shopmeldung.java", 1),
            // Plan 7.2, die Freie Truhe: EINE Sendestelle fuer alle drei Lagen -
            // Oeffnen, Abweisen und Abrechnen laufen durch dasselbe private sende(). Eine
            // Zwei hiesse, dass ein Zweig sich einen eigenen Weg gebaut hat, und der
            // waere der erste, dessen Zeilen keine Bildtafel haelt. Die Zahl ist dabei
            // nur die halbe Zusage: WAS gesendet wird, halten die Bildtafel und
            // TruhenwacheTest.
            Map.entry("Truhenwache.java", 1),
            Map.entry("Einrichtungswache.java", 1),
            Map.entry("Stadtfrieden.java", 1),
            Map.entry("SpielzeitBefehle.java", 4),
            Map.entry("Sprache.java", 2),
            // 7 seit Teil E3: der Satz, der eine Stadt ohne erfuellte Auflage
            // abweist. Ohne ihn erschien sie als warp.stadt-unbekannt, also als
            // Tippfehler.
            // +1 [C40]: keinRechtZeilen - das Reiserecht im Weg in die Stadt.
            Map.entry("WarpBefehle.java", 8),
            // 07.12.2026: sende() und die Freistadt-Absage vor der Reise.
            Map.entry("HeimatBefehle.java", 4),
            Map.entry("WegBefehle.java", 1),
            Map.entry("Werkstattwache.java", 1),
            Map.entry("Werkzeughand.java", 2),
            Map.entry("Wegfuehrung.java", 1),
            Map.entry("WerbungBefehle.java", 1),
            Map.entry("WerderBefehle.java", 1),
            Map.entry("WolkeBefehle.java", 1),
            Map.entry("LotterieBefehle.java", 1),
            Map.entry("WettbewerbBefehle.java", 1),
            Map.entry("Wettbewerbswache.java", 1),
            Map.entry("TerminBefehle.java", 1),
            Map.entry("Terminwache.java", 1),
            Map.entry("ChronikBefehle.java", 1),
            Map.entry("TeamBefehle.java", 1),
            Map.entry("MeldeBefehle.java", 1),
            Map.entry("MeldungBefehle.java", 1),
            Map.entry("Meldewache.java", 1),
            Map.entry("Steuerwache.java", 1),
            Map.entry("SteuerBefehle.java", 1),
            Map.entry("BankfachBefehle.java", 2),
            Map.entry("Bankfachfenster.java", 1),
            Map.entry("SpendenBefehle.java", 1),
            Map.entry("SchmiedBefehle.java", 1),
            // /strafe sendet an DREI Stellen: die Antwort an den Absender, die
            // Ansage an alle und die Ansage der Aufhebung. Die Strafwache an ZWEI:
            // Chat und gesperrter Befehl.
            Map.entry("StrafBefehle.java", 3),
            Map.entry("Strafwache.java", 2),
            // Zwei: die eine Sendestelle an den Spieler und die Absage an die
            // Konsole. Letztere geht an den Sender und nicht an einen Spieler
            // - darum kann sie nicht durch sende() laufen.
            Map.entry("EinsichtBefehle.java", 2),
            // NACHGEZAEHLT und nicht abgeschrieben: eine Zeile in sende(), eine in
            // nurSpieler(). Jene geht an den Sender und nicht an einen Player,
            // denn von der Konsole gibt es keinen.
            Map.entry("PortalBefehle.java", 2),
            Map.entry("Einsichtswache.java", 1),
            // Schritt 17: EINE, in sende() - sie nimmt eine Audience, also auch die
            // Konsole. Der Code geht nur hier hinaus und sonst nirgends.
            Map.entry("VerknuepfBefehle.java", 1),
            // Plan 12b.7: EINE, in sende() - auch die Absage an die Konsole und die
            // Bremse. Der Code geht in keine davon.
            Map.entry("GutscheinBefehle.java", 1),
            // A6: EINE - der Sager des Wappenmenues (Absagen, eingetragen, fern).
            Map.entry("Wappenmenue.java", 1),
            // A9: EINE - der Sager des Auftragsbretts.
            Map.entry("Auftragmenue.java", 1),
            // A14: EINE - /auftrag (Team: streitfaelle, entscheiden).
            Map.entry("AuftragBefehle.java", 1),
            // H44b: /auktion - antworte (Konsole, Antwort), fragePreis (Konsole, Nutzung,
            // Antwort nach dem Eingabefenster), stelleEin (Konsole, Antwort). Die Ansage an
            // den Ueberbotenen sendet das Plugin. Das Menue: EINE - der Sager bei Stoerung.
            Map.entry("AuktionBefehle.java", 7),
            Map.entry("Auktionmenue.java", 1),
            // A39: EINE - /buendnis (sende; Chat, Antworten und Einladung gehen dort durch).
            Map.entry("BuendnisBefehle.java", 1),
            // A31: /vorrat - Absage der Konsole und Antwort je Weg (antworte, zuende). Der
            // Ausruf an alle sendet seit dem A32-Befund ueber Festansage (Fang je Empfaenger).
            Map.entry("VorratBefehle.java", 8),
            // A31: der Sager des Vorratsmenues (Stoerung); K48: die Zeile der Kosmetikseite (Stoerung).
            Map.entry("Vorratmenue.java", 2),
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // /haus [08.12.2026, B2]: eine Sendestelle fuer die Befehle, eine fuer die
            // Meldungen an den Anwesenden (Wochenlauf, Raeumung).
            Map.entry("HausBefehle.java", 2),
            // Das Hausmenue [B5]: EINE, in senden().
            Map.entry("Hausseiten.java", 1),
            // Der Innenausbau [B9]: die Absage an der Shulkerkiste; [B10] drei mehr - der
            // Weg nach aussen, die Absage ohne Journal (weise) und die heikle Hand; [B13]
            // eine mehr - nein() fuer Teilabbau, Schildtext und Drachenei.
            Map.entry("Ausbauwache.java", 5),
            // /heirat [B39]: EINE in antworte, EINE in anDen, EINE in antworte fuer die Konsole,
            // EINE beim Beitritt; das Pfarrer-Menue EINE (Stoerung).
            Map.entry("HeiratBefehle.java", 7),
            Map.entry("Trauungmenue.java", 1),
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // Teil 8 M1: EINE, in sende() - jede Antwort von /freimarken mitglied.
            Map.entry("Mitgliedskonsole.java", 1),
            // Teil 8 M2: ZWEI - abgelaufen (nachVergabe) und die Erinnerung (erinnere).
            Map.entry("Mitgliederstand.java", 2),
            // C5: EINE - der Sager des Stallmenues (Absage, gekauft, aufgewertet, fern).
            // C12: dazu der Ruf-Knopf (die Antwort der Rufnaht).
            Map.entry("Stallmenue.java", 2),
            // C8: DREI - /pferd ohne Zusatz, rufen und heim, je an den Tipper.
            Map.entry("PferdBefehle.java", 3),
            // C12: /mitglied - an den Spieler, an die Konsole.
            Map.entry("MitgliedBefehle.java", 2),
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // D12: EINE - die Antworten der Gedenk-Seiten und der Grund an den Stifter.
            Map.entry("Gedenkseiten.java", 1),
            // [D40] je EINE Sendestelle: Werbebremse, Zweitkonten-Hinweis, /zweitkonten.
            Map.entry("Adresswache.java", 1),
            Map.entry("Zweitkontenwache.java", 1),
            Map.entry("ZweitkontenBefehle.java", 1),
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // E12: EINE - der Sager des Stadtmenues (Absagen, Antworten der Nahten).
            Map.entry("Stadtmenue.java", 1),
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            // [V45] EINE, in sende() - /hochwald, die Hochwald-Sicherung.
            Map.entry("HochwaldBefehle.java", 1),
            // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
            // Punkt 33: EINE, in sende() - nur an den Sprecher, und ohne den Code.
            Map.entry("Gutscheinwache.java", 1));

    /**
     * Wie oft jede reine Zeilen-Methode von {@code ParzellenBefehle} AUFGERUFEN wird.
     *
     * <p>Der zweite Nagel, und er faengt eine andere Fehlerklasse als der erste.
     * {@code SendewegTest} ruft diese Methoden unmittelbar auf und prueft ihr Bild - was
     * der ZWEIG mit ihnen tut, prueft es nicht. Gemessen blieb darum gruen: ein
     * handgeschriebenes {@code Component.text(...)} anstelle eines Aufrufs (die Zahl faellt
     * auf 0) und ein Zweig, der {@code nichtDeineParzelleZeilen} waehlt, wo
     * {@code aufgebenGruppeZeilen} hingehoert - dann liest der Spieler auf seinem eigenen
     * Gruppenkind "Das ist nicht deine Parzelle." und sucht den Eigentuemer. Mit dieser
     * Tafel sind beide rot: eine Zahl zu klein, die andere zu gross.
     *
     * <p>Gezaehlt wird der Aufruf und nicht die Deklaration, und auch nicht der Name als
     * Teil eines anderen: {@code bodenZeilen} steckt in {@code gruppenbodenZeilen}, und
     * genau darum steht in der Suche eine Ruecksicht auf das Zeichen davor.
     */
    private static final Map<String, Integer> AUFRUFE_IN_PARZELLENBEFEHLE =
            Map.ofEntries(
                    Map.entry("absageZeilen", 2),
                    // info und nehmen [R61a].
                    Map.entry("ankunftshausZeilen", 2),
                    Map.entry("aufgebenGruppeZeilen", 1),
                    Map.entry("aufgebenWarnungZeilen", 1),
                    Map.entry("aufgegebenZeilen", 1),
                    Map.entry("aufgetrenntZeilen", 2),
                    Map.entry("auftrennenBestaetigenZeilen", 1),
                    Map.entry("auftrennenWarnungZeilen", 1),
                    Map.entry("aufwandFehlerZeilen", 1),
                    Map.entry("aufwandZeilen", 1),
                    Map.entry("ausserhalbZeilen", 1),
                    Map.entry("bodenFehlerZeilen", 1),
                    Map.entry("bodenZeilen", 1),
                    Map.entry("freiZeilen", 1),
                    Map.entry("gruppeZuGrossZeilen", 1),
                    Map.entry("gruppenbodenZeilen", 1),
                    Map.entry("herausgeloestZeilen", 1),
                    Map.entry("herausloesenBestaetigenZeilen", 1),
                    Map.entry("herausloesenWarnungZeilen", 1),
                    Map.entry("infoKopfZeilen", 1),
                    // [K4, R2] Die Kosmetiktafel - EINMAL, hinter dem Fang um das
                    // Kosmetikhaus: Der Fang laesst die Tafel leer, und die leere zeigt
                    // die Stoerungswache. Im Fang selbst steht nur der Aufruf (31es).
                    Map.entry("kosmetiktafelZeilen", 1),
                    Map.entry("listeZeilen", 1),
                    Map.entry("markZeilen", 1),
                    Map.entry("mitbauerErteiltZeilen", 1),
                    Map.entry("mitbauerKeineParzelleZeilen", 1),
                    Map.entry("mitbauerNichtDrinZeilen", 1),
                    Map.entry("mitbauerSchonDrinZeilen", 1),
                    Map.entry("mitbauerWegErteiltZeilen", 1),
                    Map.entry("mitbauerZeilen", 1),
            // Teil G: die Tafel des Muenzhauses und der Goldverlauf. Beide tragen die
            // Stoerungswache - darum sind sie Methoden und keine Zeile im Zweig.
            Map.entry("muenzhaustafelZeilen", 1),
            Map.entry("muenzverlaufZeilen", 1),
                    Map.entry("nehmenAusserhalbZeilen", 1),
                    Map.entry("nehmenErteiltZeilen", 1),
                    // 2: beim Nehmen und vor der Frage nach einer zufaelligen [R61b].
                    Map.entry("nehmenGrenzeZeilen", 2),
                    Map.entry("nehmenKeinBaulandZeilen", 1),
                    Map.entry("nehmenSchonVergebenZeilen", 1),
                    Map.entry("nehmenSonstZeilen", 1),
                    Map.entry("nehmenZuWenigZeilen", 1),
                    Map.entry("nichtDeineParzelleZeilen", 1),
                    Map.entry("nichtInDerMarkstadtZeilen", 1),
                    Map.entry("niemandMitDemNamenZeilen", 1),
                    Map.entry("ohneParzelleZeilen", 1),
                    Map.entry("stehtNichtAufZeilen", 1),
                    // Teil F: /mark tauschen zeigt die Tafel der Wechselstube. Die
                    // zwei Richtungen stehen hier NICHT - sie rufen Tauschtext
                    // unmittelbar, und dessen Methoden zaehlt diese Tafel nicht.
                    // Gedeckt sind sie durch TauschtextTest und MarkBefehlTest.
                    Map.entry("tauschtafelZeilen", 1),
                    Map.entry("unbekannterSpielerZeilen", 1),
                    Map.entry("vergebenZeilen", 1),
                    Map.entry("verlaufZeilen", 1),
                    Map.entry("werbungZeilen", 3),
                    Map.entry("zuSchnellZeilen", 1),
                    Map.entry("zusammengelegtZeilen", 1),
                    Map.entry("zusammenlegenWarnungZeilen", 1));

    /**
     * Wie oft jede reine Absage-Methode von {@code SpielzeitBefehle} AUFGERUFEN wird.
     *
     * <p>Dieselbe Fehlerklasse wie bei {@link #AUFRUFE_IN_PARZELLENBEFEHLE}, und fuer
     * diese Datei stand sie bis zum 05.11.2026 offen: {@code SpielzeitBefehle} ist mit
     * Schritt 4 aus {@link #FARBE_ERLAUBT} heraus, bekam aber keine Tafel.
     * <b>Gemessen gruen blieb darum ein handgeschriebener Satz ANSTELLE des
     * Dateisatzes</b> - ein
     * {@code quelle.getSender().sendMessage(Component.text("Die Konsole spielt nicht."))}
     * statt {@code keineKonsoleZeilen(sprache).forEach(...)}.
     *
     * <p><b>Warum {@link #SENDESTELLEN} diesen Fehler nicht faengt:</b> Die Zahl dort
     * bleibt 4. Der Zweig sendet weiter genau einmal, nur eben seinen eigenen Satz. Probe
     * 31 bleibt gruen, weil {@code Component.text(...)} ohne Farbe auskommt; 31b, weil
     * diese Datei senden DARF; und die zwei Bildproben dieser Absagen bleiben gruen, weil
     * sie die reine Methode unmittelbar aufrufen - {@code SpielzeitBefehleTest} 33g fuer
     * die Konsole, 33h fuer den Abwesenden. Die Methode steht nach so einem Eingriff noch
     * da, nur ruft sie niemand mehr auf. Der Betreiber aendert dann
     * {@code spielzeit.keine-konsole} in der Sprachdatei, und im Spiel aendert sich
     * nichts. Genau das soll die Sprachdatei verhindern.
     *
     * <p>Eine Zahl auf 0 ist der handgeschriebene Satz oder ein ganz weggefallener
     * Aufruf; eine Zahl zu hoch heisst, der Zweig waehlt eine Absage an einer Stelle, an
     * der eine andere hingehoert. {@code nichtLesbarZeilen} statt
     * {@code keineKonsoleZeilen} waere so ein Fall - beide nehmen nur {@link Sprache},
     * das uebersetzt also anstandslos, und die Konsole laese "nicht lesbar" statt des
     * Weges, auf dem sie die Spielzeit doch bekommt.
     */
    private static final Map<String, Integer> AUFRUFE_IN_SPIELZEITBEFEHLE = Map.ofEntries(
            Map.entry("keineKonsoleZeilen", 1),
            Map.entry("nichtDaZeilen", 1),
            Map.entry("nichtLesbarZeilen", 1));

    /**
     * Wie oft jede Satzmethode von {@code Spielzeittext} AUFGERUFEN wird - im eigenen
     * Quelltext und von aussen zusammen.
     *
     * <p><b>"Von aussen" heisst aus den PROGRAMMQUELLEN</b>, nicht aus jeder Datei des
     * Projekts: {@code Quellen.alle()} liest allein {@code src/main/java/de/freimarken/paper},
     * die Proben zaehlen also nicht mit. Wer die Aufrufe aus {@code SpielzeittextTest}
     * und {@code SpielzeitBefehleTest} mitzaehlt, traegt Zahlen ein, die diese Probe nie
     * erreichen kann - und schwaecht dann die Tafel, weil sie scheinbar falsch ist.
     *
     * <p>Der Grund ist derselbe wie eine Tafel hoeher, die Luecke aber groesser: Keine
     * dieser Methoden sendet selbst, also kann {@link #SENDESTELLEN} ueber sie ueberhaupt
     * nichts sagen - {@code Spielzeittext.java} steht gar nicht in
     * {@link #SENDEN_ERLAUBT}, kann dort also keine Zahl haben.
     *
     * <p><b>Was diese Tafel allein faengt, ist gemessen.</b> Die UEBERSCHRIFT ist der
     * Fall: {@code Spielzeittext.kopfFuer} im Zweig durch ein handgeschriebenes
     * {@code Component.text("Spielzeit von " + name)} ersetzt, und der ganze Lauf blieb
     * gruen - bis auf diese Probe. Die 4 von {@code SpielzeitBefehle.java} bleibt, denn
     * gesendet wird weiter genau so oft; eine Farbe nennt der Satz nicht; und die
     * Bildproben der Anzeige rufen {@code kopfFuer} unmittelbar auf und sehen den Zweig
     * nicht. Die Ueberschrift stuende danach wieder im Programm und nicht in
     * {@code sprache-vorlage.yml}.
     *
     * <p>Fuer die ZEILEN unter der Ueberschrift ist die Tafel die zweite Wache und nicht
     * die erste: Nimmt man {@code hinweisZeile(sprache)} aus der Liste von {@code werte},
     * werden ausser dieser Probe auch sieben Bildproben rot - die Anzeige hat dann drei
     * Zeilen statt vier. Dort faengt die Tafel den Fehler nur FRUEHER und mit einer
     * Meldung, die den Namen der Methode nennt.
     *
     * <p>Gezaehlt wird im eigenen Quelltext der nackte Aufruf und auswaerts der mit
     * {@code Spielzeittext.} davor; die Deklaration zaehlt nicht mit. Die Ruecksicht auf
     * das Zeichen davor trennt {@code dauer} von {@code genaueDauer} - sonst stuende die
     * Zahl von {@code dauer} um die Aufrufe der genauen Form zu hoch.
     *
     * <p>{@code zustandZeile} steht mit darin, obwohl es {@code private} ist: Faellt sein
     * Aufruf aus {@code werte}, liest der Spieler drei Zeilen statt vier und erfaehrt
     * nicht mehr, ob seine Zeit gerade gezaehlt wird.
     */
    private static final Map<String, Integer> AUFRUFE_VON_SPIELZEITTEXT = Map.ofEntries(
            // Drei davon stehen in Beruftext: die Restfrist im Stand, die ganze
            // Frist in der Warnung und die Restfrist in der Absage. Dieselbe Rechnung
            // und nicht eine eigene - sonst liest ein Spieler an einer Stelle
            // "2 h 05 min" und an der anderen "2 Stunden" fuer dieselbe Frist.
            Map.entry("dauer", 8),
            Map.entry("genaueDauer", 2),
            Map.entry("hinweisZeile", 1),
            Map.entry("kopfFuer", 1),
            Map.entry("kopfSelbst", 1),
            Map.entry("schreibzugWartet", 1),
            Map.entry("taktAbstand", 1),
            Map.entry("werte", 1),
            Map.entry("zustandZeile", 1));

    /**
     * Welche Ueberschrift in WELCHEM Zweig von {@code /freimarken spielzeit} steht - in
     * Quellreihenfolge, gemessen.
     *
     * <p>Der vierte Nagel, und er schliesst genau die Luecke, die
     * {@link #AUFRUFE_VON_SPIELZEITTEXT} offen laesst: Vertauscht man
     * {@code kopfSelbst} und {@code kopfFuer} zwischen den zwei Zweigen, bleibt dort
     * JEDE Zahl 1 - gerufen wird beides weiter genau einmal. Gemessen am 05.11.2026:
     * der Tausch liess den ganzen Lauf gruen, 796 Proben, keine rot.
     *
     * <p>Im Spiel liest danach, wer {@code /freimarken spielzeit} tippt, "Spielzeit von
     * &lt;sich selbst&gt;" ueber seinen eigenen Zahlen - und wer nach Anna fragt, liest
     * "Deine Spielzeit" ueber Annas Zahlen. Ein echter Spielfehler, kein
     * Schoenheitsfehler.
     *
     * <p>Die Bildproben 33a bis 33i koennen das nicht sehen: Sie geben die Ueberschrift
     * SELBST herein ({@code gesendetesBild(Spielzeittext.kopfSelbst(sprache), ...)}) und
     * erreichen die zwei Zweige nie, weil es {@code Bukkit.getPlayerExact} ohne
     * laufenden Server nicht gibt. Darum liest diese Probe den Quelltext.
     */
    private static final List<String> KOPFPAARE_IN_SPIELZEITBEFEHLE = List.of(
            "zeigeEigene -> kopfSelbst",
            "zeigeFremde -> kopfFuer");

    /**
     * Wie oft jede Methode der Naht von {@code Reise} AUFGERUFEN wird.
     *
     * <p>Dieselbe Fehlerklasse wie bei {@link #AUFRUFE_IN_PARZELLENBEFEHLE}, aber mit
     * einem Zusatz, den es dort nicht gibt: In dieser Tafel stehen nicht nur die
     * {@code ...Zeilen}, sondern auch die drei {@code sende...}. <b>Ohne sie waere ein
     * ganz WEGGEFALLENER Aufruf gruen</b>, und das ist gemessen: Nimmt man das
     * {@code sendeSchonDa(sprache, spieler, name)} aus dem Zweig heraus, bleibt
     * {@link #SENDESTELLEN} bei 7 - das {@code forEach} steckt ja INNERHALB von
     * {@code sendeSchonDa} und ist noch da. Ein Spieler tippt dann {@code /warp} in die
     * Welt, in der er steht, und liest GAR NICHTS.
     *
     * <p>Die 2 bei {@code hindernisZeilen} ist keine Dublette, sondern der Kern dieser
     * Datei: {@code Reise.pruefe} laeuft ZWEIMAL - vor der Wartezeit und wenn es losgeht
     * -, und beide Aufrufer schicken ihr Ergebnis durch dieselbe Methode. Faellt eine der
     * zwei weg, prueft die Reise nur noch einmal, und in den drei Sekunden dazwischen
     * kann der Boden abgebaut worden sein. Keine andere Probe faengt das: Gesendet wird
     * weiter, nur eben seltener.
     *
     * <p>Gezaehlt wird im eigenen Quelltext, wie in 31d und 31f, und die Deklaration
     * zaehlt nicht mit. Die Ruecksicht auf das Zeichen davor trennt
     * {@code zuSchnellZeilen} von {@code zuSchnellHintereinander}.
     */
    private static final Map<String, Integer> AUFRUFE_IN_REISE = Map.ofEntries(
            Map.entry("hindernisZeilen", 2),
            Map.entry("keinPlatzAmErscheinungspunktZeilen", 1),
            Map.entry("leineReisstZeilen", 1),
            Map.entry("nichtGeklapptZeilen", 1),
            Map.entry("schonDaZeilen", 1),
            Map.entry("sendeKeinPlatzAmErscheinungspunkt", 1),
            // Zwei [06.12.2026]: nach dem abgelehnten Teleport UND wenn die Buchung der
            // Reisekosten gestoert ist - beide Male geht es nicht los.
            Map.entry("sendeNichtGeklappt", 2),
            Map.entry("sendeSchonDa", 1),
            Map.entry("zuSchnellZeilen", 1),
            Map.entry("zutrittZeilen", 1),
            // Die Reisekosten: Absage an den Knappen, an den anderen Zahler, Quittung
            // und Erstattung.
            Map.entry("zuWenigGeldZeilen", 1),
            Map.entry("andererZahltNichtZeilen", 1),
            Map.entry("sendeZuWenig", 1),
            Map.entry("bezahltZeilen", 1),
            Map.entry("erstattetZeilen", 1),
            // Das eigene Pferd [R53]: EIN Satz vor der Wartezeit (je Plan einer, gewaehlt in
            // der Methode) und EINER nach dem Sprung, wenn es nicht wiederkam.
            Map.entry("pferdZeilen", 1),
            Map.entry("pferdImStallZeilen", 1));

    /** Dasselbe fuer {@code Aufwaermzeit} - zwei Saetze, zwei Sendewege. */
    private static final Map<String, Integer> AUFRUFE_IN_AUFWAERMZEIT = Map.ofEntries(
            Map.entry("abbruchZeilen", 1),
            Map.entry("sendeAbbruch", 1),
            Map.entry("sendeWartezeit", 1),
            Map.entry("wartezeitZeilen", 1));

    /**
     * Dasselbe fuer {@code WarpBefehle} - drei Antworten, drei Aufrufe.
     *
     * <p>Hier ist die Tafel der NACHTRAG zu einer Zahl, die FALLEN musste:
     * {@link #SENDESTELLEN} ist fuer diese Datei von 6 auf 3 gegangen, weil zwei Gruppen
     * von Zeilen zu je einem Schluessel mit Umbruchmarken geworden sind. Eine 3 bleibt
     * aber eine 3, wenn ein Zweig statt des Aufrufs wieder sein eigenes
     * {@code spieler.sendMessage(Component.text(...))} schreibt: Beides ist genau EIN
     * Treffer im Sendemuster. Faellt eine Zahl hier auf 0, ist genau das geschehen - und
     * der Betreiber aendert danach seine Zeile in {@code sprache-vorlage.yml}, waehrend
     * im Spiel alles bleibt, wie es war.
     *
     * <p>Keine {@code sende...} in dieser Tafel, anders als bei {@link #AUFRUFE_IN_REISE}:
     * Hier steht das {@code forEach} im ZWEIG und nicht innerhalb einer Sendemethode, also
     * sieht {@link #SENDESTELLEN} einen ganz weggefallenen Aufruf schon selbst.
     */
    private static final Map<String, Integer> AUFRUFE_IN_WARPBEFEHLE = Map.ofEntries(
            Map.entry("keinZielZeilen", 1),
            Map.entry("weltFehltZeilen", 1),
            Map.entry("zieleZeilen", 1),
            // Die drei Zweige in die Freistaedte, nachgezogen am 11.11. Sie sendeten
            // anfangs mit sprache.eineZeile aus dem Zweig heraus - als einzige in dieser
            // Datei -, und warp.stadt-unbekannt traegt eine Umbruchmarke: Der Zweig warf,
            // statt die Absage zu senden. ZWEI fuer keineStadtweltZeilen, weil zwei
            // Zweige dieselbe Lage haben: /warp freistadt ohne Namen und mit Namen.
            Map.entry("keineStadtweltZeilen", 2),
            Map.entry("welcheStadtZeilen", 1),
            Map.entry("keineStadtZeilen", 1),
            // Teil E3: die Absage an eine Stadt, deren Auflage offen ist. EIN Aufruf -
            // der Riegel sitzt an genau einer Stelle, zwischen dem gefundenen Namen
            // und der Reise.
            Map.entry("ohneAuflageZeilen", 1),
            // C40: das Reiserecht vor jeder Reise in eine Stadt - auch /buendnis reise.
            Map.entry("keinRechtZeilen", 1));

    /**
     * Dasselbe fuer {@code RueckwegBefehle} - EIN Satz und EIN Wortstueck.
     *
     * <p>{@code letzterOrtWort} steht mit darin, und das ist der eigentliche Grund fuer
     * diese Tafel: Es ist kein gesendeter Satz, sondern das {@code Art.WORT}, das als
     * Reiseziel in vier FREMDE Saetze geht. {@link #SENDESTELLEN} kann darueber nichts
     * sagen - die Zahl dieser Datei ist 1 und war 1 -, und {@link #SENDEWEG} sieht es
     * nicht, weil es nichts sendet. Faellt sein Aufruf weg und steht die Wendung wieder
     * als Zeichenkette im {@code reise.fuehre(...)}, faengt das sonst allein
     * {@link #jederSchluesselWirdGesendet}, und zwar mit der Meldung "Schluessel wird
     * nirgends benutzt" statt mit dem Namen der Stelle.
     */
    private static final Map<String, Integer> AUFRUFE_IN_RUECKWEGBEFEHLE = Map.ofEntries(
            Map.entry("keinOrtGemerktZeilen", 1),
            Map.entry("letzterOrtWort", 1));

    /**
     * Welche WACHE in {@code Reise.pruefe} welches {@code Hindernis} waehlt - gemessen.
     *
     * <p>Der Nagel, den eine Zaehltafel nicht schlagen kann, und der Grund steht in den
     * Saetzen selbst: Von den fuenf Hindernissen unterscheiden sich zwei in GENAU EINEM
     * Wort - "ausserhalb der Welthoehe" gegen "ausserhalb der Weltgrenze" -, und sie
     * teilen die ersten 57 Zeichen. <b>Vertauscht man die zwei zwischen ihren Wachen,
     * bleibt in {@link #AUFRUFE_IN_REISE} jede Zahl gleich</b>, denn gerufen wird weiter
     * genau zweimal {@code hindernisZeilen}; und {@code SendewegTest} 33ac bleibt
     * ebenfalls gruen, weil es die Aufzaehlung durchgeht und gar nicht sieht, welche
     * BEDINGUNG eine Konstante liefert. Im Spiel liest dann ein Spieler, der einen Ort
     * jenseits der Weltgrenze anspringt, der Ort liege ausserhalb der Welthoehe - und
     * sucht an der falschen Stelle.
     *
     * <p>Gepaart wird mit der BEDINGUNG und nicht bloss in Quellreihenfolge: Eine blosse
     * Liste der fuenf Konstanten waere auch dann gruen, wenn zwei ganze
     * {@code if}-Bloecke die Plaetze tauschen - was kein Fehler ist -, aber sie sagte
     * nichts darueber, WELCHE Frage welche Antwort bekommt. Der Name der gefragten
     * Methode ist dafuer der haltbarste Griff: {@code getMaxHeight} steht nur in der
     * Hoehenwache, {@code getWorldBorder} nur in der Grenzwache.
     */
    private static final List<String> HINDERNISPAARE_IN_REISE = List.of(
            "isWorldLoaded -> WELT_NICHT_GELADEN",
            "getVehicle -> ZU_PFERD",
            "getMaxHeight -> AUSSERHALB_DER_WELTHOEHE",
            "getWorldBorder -> AUSSERHALB_DER_WELTGRENZE",
            "taugt -> KEIN_PLATZ_MEHR");

    /**
     * Welches Ereignis von {@code Aufwaermzeit} welchen {@code Abbruchgrund} mitgibt.
     *
     * <p>Dieselbe Fehlerklasse wie eine Tafel hoeher, und dieselben zwei Saetze, die sich
     * nur im Anfang unterscheiden: Sie teilen die letzten 39 Zeichen
     * (" - die Reise ist abgebrochen."). Vertauscht liest ein Spieler, der
     * geschlagen wurde, "Bewegt" - und sucht einen Fehler in der Steuerung, wo ein Kampf
     * war.
     *
     * <p><b>Die Tafel traegt ZWEI Paare, und die Suche findet DREI Zweige.</b> Das ist
     * die zweite Zusage dieser Probe: {@code beimAbmelden} bricht ABSICHTLICH ohne
     * Meldung ab - es liest sie niemand mehr -, und dass dort kein dritter Grund
     * auftaucht, ist damit festgenagelt. Wer einen hinzufuegt, aendert das Spielbild und
     * bekommt eine rote Probe statt eines stummen Satzes an einen abgemeldeten Spieler.
     *
     * <p><b>Seit R53 DREI Paare bei vier Zweigen:</b> {@code beimReiten} - wer im Sattel
     * seines eigenen Pferdes wartet, bewegt sich ueber das Fahrzeug - ist derselbe
     * Sachverhalt wie der Schritt und waehlt darum BEWEGT. SCHADEN dort hiesse, ein Reiter,
     * der lostrabt, laese, er sei geschlagen worden.
     */
    private static final List<String> ABBRUCHPAARE_IN_AUFWAERMZEIT = List.of(
            "beimSchritt -> BEWEGT",
            "beimReiten -> BEWEGT",
            "beiSchaden -> SCHADEN");

    /**
     * Welcher ZWEIG von {@code Reise.fuehre} welchen Sendeweg ruft - gemessen.
     *
     * <p>Die Luecke, die die Tafeln darueber offen liessen, und sie liegt eine Lage
     * HOEHER als sie: {@link #AUFRUFE_IN_REISE} zaehlt, WIE OFT jeder Sendeweg gerufen
     * wird, {@link #HINDERNISPAARE_IN_REISE} paart die Wachen INNERHALB von
     * {@code pruefe}. <b>Welcher Zweig welchen Sendeweg ruft, stand nirgends.</b> Alle
     * drei Sendewege tragen die Signatur {@code (Sprache, Player, String)} und tauschen
     * darum widerstandslos die Plaetze. Gemessen am 05.11.2026: zwei solche Tausche
     * liessen den ganzen Lauf gruen, je 836 Proben, keine rot.
     *
     * <p>Der schlimmere der zwei geht so: Ein Spieler, der schon in der Zielwelt steht,
     * liest "In der Welt kornmark ist am Erscheinungspunkt kein Platz zum Stehen. Das ist
     * nichts, was du beheben kannst - melde es." Und der echte Betreiberfehler meldet
     * sich als "Du bist schon in der Welt kornmark." - niemand meldet mehr etwas, und der
     * Erscheinungspunkt bleibt kaputt.
     *
     * <p>Gepaart wird ueber den Namen der gefragten WACHE, wie bei
     * {@link #HINDERNISPAARE_IN_REISE} und aus demselben Grund: Ein umgestellter
     * Vergleich macht diese Probe nicht rot, ein vertauschter Sendeweg schon.
     * {@code getWorld} steht in der Weltwache, {@code isEmpty} in der Ankunftswache,
     * {@code geklappt} in der Auswertung des Teleports.
     */
    private static final List<String> ZWEIGPAARE_IN_REISE = List.of(
            "getWorld -> sendeSchonDa",
            "isEmpty -> sendeKeinPlatzAmErscheinungspunkt",
            "geklappt -> sendeNichtGeklappt");

    /**
     * Wer reist und wessen Name genannt wird - an der einen Aufrufstelle mit ZWEI
     * Spielern.
     *
     * <p>{@code Reise} und {@code Aufwaermzeit} senden an GENAU EINEN Empfaenger, immer
     * den Reisenden. Innerhalb dieser zwei Dateien ist darum nichts zu vertauschen: ein
     * Wert, ein Leser. <b>Vertauschbar ist es allein an der Aufrufstelle in
     * {@code AnfragenBefehle}</b>, wo {@code /tpaccept} aus der Anfrage ausrechnet, wer
     * wandert und wer bleibt, und dann {@code reise.fuehre(wandert, bleibt.getLocation(),
     * bleibt.getName())} ruft: Gesendet wird an den WANDERNDEN, genannt wird der Name des
     * BLEIBENDEN. Vertauscht liest Anna "Nach 3 Sekunden geht es nach Anna" - ihren
     * eigenen Namen -, und ausserdem wird der falsche Spieler teleportiert.
     *
     * <p><b>Die zwei Ternaere stehen MIT in der Tafel, und das war ein Nachzug.</b> Der
     * Aufruf allein genuegt nicht: Dreht man zwei Zeilen hoeher die Zuweisungen,
     * bleibt {@code reise.fuehre(wandert, bleibt.getLocation(), bleibt.getName())}
     * buchstaeblich dasselbe - gemessen am 05.11.2026 lief der ganze Lauf dann gruen
     * durch, 836 Proben. Im Spiel wird danach der FALSCHE Spieler teleportiert.
     *
     * <p>Keine der sonstigen Proben faengt das. Der Zweig ist ohne laufenden Server nicht
     * aufrufbar ({@code Bukkit.getPlayer}, und fuer {@code Reise} gibt es keinen
     * Stellvertreter), {@code AufrufstelleTest} 34p/34q erreichen nur die Sendewege, und
     * jede Zaehltafel bleibt unveraendert - gerufen wird {@code fuehre} weiter genau
     * einmal. Darum liest diese Probe den Quelltext.
     *
     * <p><b>Nur EINE Zeile, und das ist Absicht.</b> Die vier anderen Aufrufer von
     * {@code fuehre} ({@code WarpBefehle}, {@code Torwache}, {@code RueckwegBefehle},
     * {@code FreimarkenPlugin}) geben je EINEN Spieler und eine Aufschrift mit, die
     * nicht von einem zweiten Spieler kommt - dort ist nichts zu tauschen. Eine Zeile
     * fuer sie waere eine Tafel ohne Fehlerklasse, und sie waere ausserdem rot geworden,
     * als der zweite Zug dieses Schrittes die Aufschrift von {@code /zurueck} in die
     * Sprachdatei geholt hat - darum traegt sie weiter nur die eine Zeile.
     */
    private static final List<String> REISEPAARE_IN_ANFRAGENBEFEHLE = List.of(
            "wandert = annehmerWandert ? annehmer : fragender",
            "bleibt = annehmerWandert ? fragender : annehmer",
            "wandert reist, Ort von bleibt, Name von bleibt");

    /**
     * Welche reine Methode von {@code AnfragenBefehle} an WELCHEN Spieler geht - in
     * Quellreihenfolge, gemessen.
     *
     * <p>Der dritte Nagel, und er faengt die Fehlerklasse, die {@code /tpa} eigen ist:
     * <b>ZWEI Empfaenger in EINEM Zweig.</b> {@code frage} schickt eine Zeile an den
     * Fragenden und zwei an den Angefragten, {@code nimmAn} an beide. {@code SendewegTest}
     * ruft die reinen Methoden unmittelbar auf und sieht den Empfaenger darum gar nicht:
     * Vertauscht ein Zweig die zwei Spieler, bleibt jede Tafel dort gruen - und im Spiel
     * liest der Fragende, er moechte zu sich selbst kommen, und der Annehmer, er selbst
     * habe angenommen. Beides ist ein echter Spielfehler und kein Schoenheitsfehler.
     *
     * <p>Dieselbe Tafel faengt auch einen handgeschriebenen Satz anstelle eines Aufrufs:
     * Dann fehlt das Paar, und das ist unabhaengig von {@link #SENDESTELLEN} - ein
     * {@code annehmer.sendMessage(Component.text("..."))} laesst die ZAHL unveraendert.
     *
     * <p>Die Spielernamen sind hier Teil der Zusage. Das ist Absicht und derselbe Zweck
     * wie bei den Tafeln darueber: Wer eine Zeile aendert, soll es im Diff sehen.
     */
    private static final List<String> SENDEPAARE_IN_ANFRAGENBEFEHLE = List.of(
            "nichtDaZeilen -> fragender",
            "beiDirZeilen -> fragender",
            "stehtNochZeilen -> fragender",
            "stellenFragerZeilen -> fragender",
            "stellenAngefragtZeilen -> angefragter",
            "niemandFragtZeilen -> annehmer",
            "fragenderWegZeilen -> annehmer",
            "nimmAnAnnehmerZeilen -> annehmer",
            "nimmAnFragerZeilen -> fragender",
            "weitereZeilen -> annehmer",
            "lehneAbZeilen -> annehmer");

    /**
     * Welche Wache der {@code Schutzwache} welchen Handbalken waehlt - in
     * Quellreihenfolge, gemessen.
     *
     * <p><b>VIER Wortlaute hinter EINER Sendestelle</b>, und das ist genau die Lage,
     * die eine Zaehltafel nicht deckt: {@link #SENDESTELLEN} fuehrt {@code Schutzwache}
     * mit einer Eins, vorher wie nachher, und eine Eins bleibt eine Eins, wenn zwei
     * Gruende die Plaetze tauschen. Alle vier Methoden der Naht tragen ausserdem fast
     * dieselbe Signatur ({@code (Sprache)} dreimal), tauschen also widerstandslos.
     *
     * <p><b>Der Grenzternaer steht mit ZWEI Zeilen darin, und das ist die Lehre aus
     * Schritt 5.</b> Dort liess sich ein Ternaer drehen, ohne dass eine Probe rot wurde;
     * eine Zeile fuer die Wache allein saehe nur die DANN-Seite. Vertauscht liest ein
     * Spieler auf einer freien Parzelle innerhalb der Stadt "Hier endet die
     * Markstadt" - und draussen, wo nie etwas vergeben wird, die Aufforderung, sie
     * mit {@code /parzelle nehmen} zu holen.
     *
     * <p><b>Die letzte Zeile ist die ANDERE Frage: woher der Name kommt.</b> Der
     * Spieler liest den Namen des EIGENTUEMERS und nicht seinen eigenen - dieselbe
     * Fehlerklasse wie {@link #REISEPAARE_IN_ANFRAGENBEFEHLE}, nur spiegelbildlich.
     * Heute ist der Tausch in {@code grund} nicht moeglich, weil dort gar kein
     * {@code Player} im Blickfeld steht; diese Zeile nagelt fest, dass es so bleibt.
     * Wer die Naht einen Leser mitgeben laesst und {@code spieler.getName()} einsetzt,
     * verliert diesen Treffer und wird rot - ein Besucher laese sonst seinen eigenen
     * Namen und hielte die Parzelle fuer seine.
     *
     * <p>Gepaart wird ueber den Namen der gefragten METHODE, wie bei
     * {@link #HINDERNISPAARE_IN_REISE} und aus demselben Grund: {@code feldBei} steht
     * nur in der Wegwache, {@code enthaelt} nur in der Grenzwache, und ein umgestellter
     * Vergleich macht diese Probe nicht rot.
     */
    private static final List<String> WACHENPAARE_IN_SCHUTZWACHE = List.of(
            "feldBei -> wegUndMauerBalken",
            "enthaelt/dann -> parzelleFreiBalken",
            "enthaelt/sonst -> ausserhalbBalken",
            "fremdeParzelleBalken <- eigentuemer()");

    /**
     * Welches Ereignis der {@code Ankunftswache} welchen Satz waehlt - in
     * Quellreihenfolge, gemessen.
     *
     * <p><b>Zwei Saetze, zwei Sendestellen - und gerade darum eine Paartafel.</b>
     * {@link #SENDESTELLEN} fuehrt diese Datei mit einer Zwei, vorher wie nachher, und
     * eine Zwei bleibt eine Zwei, wenn die zwei Blaetter die Methoden tauschen. Beide
     * Saetze sind grau, gehen an denselben Empfaengertyp und stehen in derselben Datei;
     * beide Methoden der Naht tragen dieselbe Signatur {@code (Sprache)} und tauschen
     * also widerstandslos. Auch {@link #FARBE} und {@link #SENDEWEG} bleiben davon
     * unberuehrt, und {@code SendewegTest} 33ak ruft die zwei Methoden unmittelbar auf -
     * es sieht das waehlende Ereignis gar nicht.
     *
     * <p>Vertauscht liest ein Spieler, der in einem Bett schlaeft, "Hier ist Abenteuer:
     * ansehen und benutzen" - und wer Altfurt betritt, sein Spawnpunkt sei nicht
     * gesetzt worden, obwohl er gar keinen setzen wollte. Das ist dieselbe Fehlerklasse
     * wie {@link #ABBRUCHPAARE_IN_AUFWAERMZEIT}, nur zwischen Ereignissen statt
     * zwischen Wachen.
     *
     * <p>Gepaart wird ueber den NAMEN DES ANLASSES und nicht ueber den der Methode, in
     * der er steht: {@code RESPAWN_ANCHOR} steht nur in der Wache des gesetzten
     * Spawnpunkts, {@code ADVENTURE} nur im Zweig des Spielmodus. Ein umgestellter
     * Vergleich macht diese Probe damit nicht rot, ein vertauschter Satz schon.
     *
     * <p><b>Seit dem 06.11.2026 sieht {@code AnkunftswacheTest} 37 und 37d das
     * waehlende Ereignis doch</b> - es baut die zwei Ereignisse und liest, was beim
     * Spieler ankommt. Diese Tafel bleibt und bewacht weiter, was ein Durchlauf
     * nicht sieht: dass der Anlass {@code RESPAWN_ANCHOR} UEBERHAUPT noch im
     * Quelltext steht. Gemessen am 06.11.2026 machten fuenf Eingriffe an den zwei
     * Wachen nur die Durchlaufproben rot und liessen diese Tafel gruen - umgekehrt
     * faengt sie einen Anlass, der ganz verschwindet.
     */
    private static final List<String> SENDEPAARE_IN_ANKUNFTSWACHE = List.of(
            "RESPAWN_ANCHOR -> keinSpawnpunktZeilen",
            "ADVENTURE -> abenteuerZeilen");

    /**
     * Welche Art jeder Wachensatz traegt - in der Reihenfolge der Aufzaehlung.
     *
     * <p>Eine Tafel und keine Zahl, und das ist gemessen. {@code SprachlisteTest} 21c
     * nagelt die Umbruchsperre an EINEM Handbalken fest, weil sie ihn namentlich nennt;
     * faellt die Art eines der drei anderen auf {@link Satz.Art#SATZ}, bleibt der ganze
     * Lauf gruen - mit einem Eingriff genau dieser Form belegt: 852 Proben, 0 rot.
     * Dann darf der Betreiber dort eine Umbruchmarke setzen, und die zweite Zeile
     * verschwindet stumm ueber dem Gegenstandsgurt.
     *
     * <p>Die LISTE und keine Menge, wie bei den Paartafeln: Ein Tausch zwischen zwei
     * Konstanten liesse die Menge unveraendert.
     */
    private static final List<String> ARTEN_IN_WACHESATZ = List.of(
            "SCHUTZ_WEG_UND_MAUER -> HANDBALKEN",
            "SCHUTZ_PARZELLE_FREI -> HANDBALKEN",
            "SCHUTZ_AUSSERHALB -> HANDBALKEN",
            "SCHUTZ_FREMDE_PARZELLE -> HANDBALKEN",
            // Teil C: die drei Handbalken des Ladenschutzes. HANDBALKEN und nicht SATZ -
            // ein Handbalken nimmt EINE Zeile, und eine Umbruchmarke darin verschwindet
            // stumm. Gerade bei "der Laden von X" waere das schlimm: Der Spieler saehe
            // die Absage und nicht, wem der Stand gehoert.
            "SCHUTZ_FREMDER_LADEN -> HANDBALKEN",
            "SCHUTZ_LADEN_FREI -> HANDBALKEN",
            "SCHUTZ_LADEN_GESTOERT -> HANDBALKEN",
            "SCHUTZ_EINRICHTUNG -> HANDBALKEN",
            // Die Stadtwache [11.11.2026]. ALLE SECHS Handbalken, und das ist
            // keine Gewohnheit: Ein Satz, den ein Spieler liest, waehrend er
            // baut, darf den Bau nicht unterbrechen - sendActionBar nimmt ein
            // Component und keine Liste.
            "SCHUTZ_STADT_LEERE -> HANDBALKEN",
            "SCHUTZ_STADT_AUSSERHALB -> HANDBALKEN",
            "SCHUTZ_ANKUNFTSFELD -> HANDBALKEN",
            "SCHUTZ_STADT_FREI -> HANDBALKEN",
            "SCHUTZ_STADT_VERFALLEN -> HANDBALKEN",
            "SCHUTZ_STADT_AUSBAU -> HANDBALKEN",
            "SCHUTZ_FREMDE_STADT -> HANDBALKEN",
            // Auch dieser ist ein Handbalken, und hier ist es besonders wichtig:
            // Er erscheint, waehrend jemand BAUT - eine zweite Zeile wuerde dort
            // stumm verschwinden, und der Stadtbesitzer wuesste nicht, warum sein
            // Block nicht steht.
            "SCHUTZ_FREMDES_GRUNDSTUECK -> HANDBALKEN",
            "SCHUTZ_BUERGER_DARF_NICHT -> HANDBALKEN",
            "SCHUTZ_STADT_GESTOERT -> HANDBALKEN",
            // Die fuenf Lagen von Hafenwerder [Schritt 10].
            "SCHUTZ_INSEL_MEER -> HANDBALKEN",
            "SCHUTZ_INSEL_ANKUNFT -> HANDBALKEN",
            "SCHUTZ_INSEL_FREI -> HANDBALKEN",
            "SCHUTZ_FREMDE_INSEL -> HANDBALKEN",
            "SCHUTZ_INSEL_GESTOERT -> HANDBALKEN",
            // Schritt 11: drei Lagen in Wolkenwerder. Die fremde Insel und das
            // Gestoert-Wort fehlen hier mit Absicht - die gelten fuer BEIDE
            // Inselwelten und sagen dort Wort fuer Wort dasselbe.
            "SCHUTZ_WOLKE_LEERE -> HANDBALKEN",
            "SCHUTZ_WOLKE_ANKUNFT -> HANDBALKEN",
            "SCHUTZ_ANKUNFTSHAUS -> HANDBALKEN",
            "SCHUTZ_WOLKE_FREI -> HANDBALKEN",
            "SCHUTZ_HOCHWALD_FREMD -> HANDBALKEN",
            "SCHUTZ_HOCHWALD_GESTOERT -> HANDBALKEN",
            "ANKUNFT_KEIN_SPAWNPUNKT -> SATZ",
            "ANKUNFT_ABENTEUER -> SATZ",
            "ANKUNFT_HEIMGEHOLT -> SATZ",
            "PORTAL_KEIN_AUSGANG -> SATZ",
            "FRIEDEN_GESPERRT -> HANDBALKEN",
            // Die Werkstatt [07.12.2026]: drei Handbalken durch EIN gedrosseltes melde.
            "WERKSTATT_REPARATUR -> HANDBALKEN",
            "WERKSTATT_MENDING -> HANDBALKEN",
            "WERKSTATT_VERZIERUNG -> HANDBALKEN",
            "WERKSTATT_GRAVUR -> HANDBALKEN");

    /**
     * Welche Art JEDE Konstante von {@code BundSatz} traegt - in
     * Deklarationsreihenfolge.
     *
     * <p>Dieselbe Bauart wie {@link #ARTEN_IN_WACHESATZ} - und hier ist sie noetig,
     * weil die zwei Arten von {@code BundSatz} zwei verschiedene WEGE sind und nicht
     * bloss zwei Formen desselben: Die neun Befehlsbeschreibungen gehen als nackter
     * Text an den Befehlsbaum, die neun Spielerzeilen als Component in den Chat.
     * Bei {@code WacheSatz} liegen HANDBALKEN und SATZ naeher beieinander. Dass mehrere
     * Aufzaehlungen zwei oder drei Arten tragen, ist der Normalfall - diese Tafel
     * steht nicht fuer eine Besonderheit, sondern fuer den Schaden.
     *
     * <p>Beide Richtungen sind im Spiel sichtbar, und zwar verschieden:
     * Wird eine Spielerzeile zu {@code WORT}, ist schon ihr Farbtag beim LADEN
     * eine Klage und es gilt wieder der ausgelieferte Satz; wird eine
     * Befehlsbeschreibung zu {@code SATZ}, wirft {@link Sprache#wort} beim
     * Anmelden der Befehle - und dann steht der Server ohne {@code /help}-Text da.
     *
     * <p>Die LISTE und keine Menge, wie bei den Paartafeln: Ein Tausch zwischen
     * zwei Konstanten liesse die Menge unveraendert.
     */
    private static final List<String> ARTEN_IN_BUNDSATZ = List.of(
            "BEFEHL_FREIMARKEN -> WORT",
            "BEFEHL_PARZELLE -> WORT",
            "BEFEHL_MARK -> WORT",
            "BEFEHL_WARP -> WORT",
            "BEFEHL_ZUHAUSE -> WORT",
            "BEFEHL_ZURUECK -> WORT",
            "BEFEHL_TPA -> WORT",
            "BEFEHL_TPAHERE -> WORT",
            "BEFEHL_TPACCEPT -> WORT",
            "BEFEHL_TPDENY -> WORT",
            "BEFEHL_BERUF -> WORT",
            "BEFEHL_MARKT -> WORT",
            "BEFEHL_HANDEL -> WORT",
            "BEFEHL_TERMINE -> WORT",
            "BEFEHL_LADEN -> WORT",
            "BEFEHL_FREISTADT -> WORT",
            "BEFEHL_SHOP -> WORT",
            "BEFEHL_WERDER -> WORT",
            "BEFEHL_WOLKE -> WORT",
            "BEFEHL_RANG -> WORT",
            "BEFEHL_MENU -> WORT",
            "BEFEHL_REGELN -> WORT",
            "BEFEHL_HILFE -> WORT",
            "BEFEHL_WIKI -> WORT",
            "BEFEHL_LOTTERIE -> WORT",
            "BEFEHL_WETTBEWERB -> WORT",
            "BEFEHL_TEAM -> WORT",
            "BEFEHL_MELDEN -> WORT",
            "BEFEHL_MELDUNG -> WORT", "BEFEHL_BUGREPORT -> WORT",
            "BEFEHL_STRAFE -> WORT",
            "BEFEHL_BANNLISTE -> WORT",
            "BEFEHL_EINSEHEN -> WORT",
            "BEFEHL_VERKNUEPFEN -> WORT",
            "BEFEHL_GUTSCHEIN -> WORT",
            "BEFEHL_PORTAL -> WORT",
            "BEFEHL_FUNDE -> WORT",
            "BEFEHL_RENNEN -> WORT",
            "BEFEHL_JAGD -> WORT",
            "BEFEHL_RUNDGANG -> WORT",
            "BEFEHL_WEG -> WORT",
            "BEFEHL_STEUER -> WORT",
            "BEFEHL_SPENDEN -> WORT",
            "BEFEHL_BUNDESPROJEKT -> WORT",
            "BEFEHL_SCHMIED -> WORT",
            "BEFEHL_BANKFACH -> WORT",
            "BEFEHL_HAUS -> WORT",
            "BEFEHL_HEIRAT -> WORT",
            "BEFEHL_PFERD -> WORT",
            "BEFEHL_MITGLIED -> WORT",
            "BEFEHL_AUFTRAG -> WORT",
            "BEFEHL_VORRAT -> WORT",
            "BEFEHL_AUKTION -> WORT",
            "BEFEHL_ZWEITKONTEN -> WORT",
            "BEFEHL_HOCHWALD -> WORT",
            "BEFEHL_BUENDNIS -> WORT",
            "BEFEHL_LOCKMITTEL -> WORT",
            "BEFEHL_UEBERFALL -> WORT",
            "BEFEHL_FRAGE -> WORT",
            "BEFEHL_WERBUNG -> WORT",
            "BEFEHL_FERTIGKEITEN -> WORT",
            "STAND_KOPF -> SATZ",
            "STAND_VERSION -> SATZ",
            "STAND_ABLAGE_FLUECHTIG -> SATZ",
            "STAND_ABLAGE_MARIADB -> SATZ",
            "STAND_BEFEHLE -> SATZ",
            "STAND_BEFEHLE_VERWALTUNG -> SATZ",
            "PREIS_GRATIS -> SATZ",
            "PREIS_KOSTET -> SATZ",
            "PREIS_AUSGEGEBEN -> SATZ");

    /**
     * Wie oft jede Satzmethode von {@code Beruftext} AUFGERUFEN wird - die dritte
     * Zahltafel dieser Art.
     *
     * <p>Derselbe Nagel wie {@link #AUFRUFE_VON_SPIELZEITTEXT} und
     * {@link #AUFRUFE_VON_BUNDTEXT}, gegen dieselbe Fehlerklasse: {@code Beruftext}
     * SENDET nicht, also sagt {@link #SENDESTELLEN} ueber seine Methoden nichts.
     * Schreibt ein Zweig von {@code /beruf} seine Zeile wieder selbst, bleibt die 1 bei
     * {@code BerufeBefehle.java} stehen - und der Betreiber aendert danach seine
     * {@code sprache.yml}, ohne dass sich im Spiel etwas aendert.
     *
     * <p>Die beiden grossen Zahlen sind die interessanten. {@code name} steht zehnmal,
     * und zwar weil JEDER Satz, der einen Beruf nennt, sein Wort aus der Sprachdatei
     * holt: Faellt ein Aufruf weg, liest ein Spieler an genau einer Stelle den
     * technischen Schluessel - "du bist jetzt bergmann". {@code mitNamen} steht viermal,
     * fuer die vier Absagen, die einen Beruf nennen.
     *
     * <p>{@code absageZeilen} steht zweimal und nicht einmal: Der Zweig {@code waehlen},
     * der Zweig {@code verlassen} und die Stelle, an der zwischen Urteil und Buchung
     * etwas anderes gebucht hat. Die dritte ist die unauffaelligste - ohne sie laese ein
     * Spieler, dessen Geld gerade weggebucht wurde, gar nichts.
     */
    private static final Map<String, Integer> AUFRUFE_VON_BERUFTEXT = Map.ofEntries(
            Map.entry("absageZeilen", 2),
            Map.entry("aufgezaehlt", 1),
            Map.entry("gewaehltZeilen", 1),
            Map.entry("listeZeilen", 1),
            Map.entry("mitNamen", 4),
            Map.entry("name", 15),
            Map.entry("standZeilen", 1),
            Map.entry("verlassenZeilen", 1),
            Map.entry("warnungZeilen", 1));

    /**
     * Wie oft jede Methode von {@code Bundtext} AUFGERUFEN wird - nachgezaehlt,
     * nicht geschaetzt.
     *
     * <p>Derselbe Nagel wie {@link #AUFRUFE_VON_SPIELZEITTEXT}, gegen dieselbe
     * Luecke: {@code Bundtext} sendet nicht, also sagt {@link #SENDESTELLEN} ueber
     * seine zwei Methoden gar nichts. Schreibt {@code zeigeStand} seine Zeilen
     * wieder selbst, faellt die Zahl hier auf 0, waehrend die 35 dort unveraendert
     * stehen bleibt - ein Spieler liest dann weiter dieselben Worte, und der
     * Betreiber aendert seine {@code sprache.yml} ohne jede Wirkung.
     *
     * <p>Und die andere Richtung: Ruft ein Zweig die Methode des anderen, steht
     * eine Zahl auf 2 und die andere auf 0.
     */
    private static final Map<String, Integer> AUFRUFE_VON_BUNDTEXT = Map.ofEntries(
            Map.entry("preisZeilen", 1),
            Map.entry("standZeilen", 1));

    /**
     * WOHER jedes Argument der zwei Nahtaufrufe kommt - in Quellreihenfolge,
     * gemessen.
     *
     * <p><b>Erst Bauschritt 7 hat diesen Fehler ueberhaupt moeglich gemacht.</b>
     * Im Zeugen c8bd801 standen die drei Fassungen inline in EINER Zeichenkette,
     * die Ablage in einem Ternaer und das Recht in einem eigenen {@code if} - ein
     * Tausch war nicht formulierbar. Jetzt stehen drei {@code String} nebeneinander,
     * dann zwei {@code boolean}, und im zweiten Aufruf zwei {@code long}. Jeder
     * Tausch innerhalb einer Gruppe uebersetzt fehlerfrei.
     *
     * <p>Und keine andere Probe sieht ihn: {@link #AUFRUFE_VON_BUNDTEXT} zaehlt nur
     * die Aufrufe, {@code SendewegTest} 33am und die Bildtafel rufen die Naht mit
     * EIGENEN Probewerten auf und kennen den Aufrufort nicht, und {@code AufrufstelleTest}
     * erreicht die Zweige ohne Server gar nicht.
     *
     * <p>Im Spiel: Ein Server mit Datenbank sagt rot "Ablage fluechtig" - oder, was
     * schlimmer ist, ein fluechtiger sagt "Ablage MariaDB", die Spieler bauen darauf
     * und verlieren beim Neustart alles. Bei den zwei Betraegen nennt {@code /freimarken}
     * {@code preis} als Preis die Summe des Bisherigen, und der Spieler rechnet falsch.
     */
    private static final List<String> QUELLEN_DER_BUNDNAHT = List.of(
            "standZeilen: stand.version, stand.javaFassung, stand.minecraft,"
                    + " stand.fluechtig, hasPermission",
            "preisZeilen: preisFuerNaechste, gesamtpreisFuer",
            "BundBefehle.Stand: getPluginMeta, Runtime.version,"
                    + " getMinecraftVersion, fluechtig",
            "BundBefehle: spielzeitBefehle.spielzeit, zeigeWelt,"
                    + " zeigeVorgenerierung, neulade, bringeZurParzelle,"
                    + " grenze.von, grenze.bis");

    /**
     * Wer die zwei Listen von {@code /freimarken} bekommt - in Quellreihenfolge.
     *
     * <p>Das Werkzeug stand schon da: {@link #SENDEPAAR} ist seit Schritt 3 in Gebrauch
     * (31e fuer {@code AnfragenBefehle}), nur nicht auf dieser Datei. Ginge das
     * {@code forEach} an einen anderen {@code Audience} - etwa an
     * {@code getServer().getConsoleSender()} -, blieben 35 Sendestellen, 1/1 Aufrufe,
     * 0 Farben und jedes Bild gruen, und der Spieler bekaeme auf {@code /freimarken}
     * keine Antwort.
     */
    private static final List<String> SENDEPAARE_IN_BUNDBEFEHLE = List.of(
            "standZeilen -> empfaenger",
            "preisZeilen -> empfaenger");

    /**
     * Wessen Drossel gilt und wer den Handbalken liest - vier Stellen in
     * {@code Schutzwache}, in Quellreihenfolge.
     *
     * <p>Beides war unsichtbar, solange keine Probe den Zweig DURCHLIEF, und beides
     * ist mit einem Eingriff belegt, der sonst gruen blieb. Geht der Balken an
     * {@code Bukkit.getOnlinePlayers().iterator().next()}, liest ein Unbeteiligter
     * "Diese Parzelle gehoert Bert", waehrend der Abgewiesene nicht erfaehrt, warum
     * sein Block nicht bricht. Und liest die Drossel {@code letzteMeldung.values()}
     * statt des eigenen Schluessels, macht ein einziger Spieler die Wache fuer ALLE
     * zwei Sekunden stumm - beides im Spiel sofort sichtbar, beides von jeder
     * Zahltafel ungesehen.
     *
     * <p><b>Seit dem 06.11.2026 gibt es den echten Durchlauf</b>, und diese Tafel
     * ist nicht mehr der einzige Riegel: {@code SchutzwacheTest} 36c laesst zwei
     * Spieler wirklich abweisen und liest, was bei ihnen ankommt. Moeglich wurde
     * das durch {@code Serverprobe} - einen Stellvertreter unter
     * {@code Bukkit.setServer}, denn der Klasseninitialisierer der Wache fragt
     * ueber {@code Tag.FLOWER_POTS} nach {@code Bukkit.server}.
     *
     * <p><b>Die Tafel bleibt trotzdem, und das ist kein Doppel.</b> Sie liest den
     * Quelltext und faengt damit eine andere Gattung: einen Griff in die Drossel,
     * der ganz verschwindet, und einen Empfaenger, der ein anderer wird. Gemessen
     * am 06.11.2026: Drei Eingriffe - die Grenzfrage verdreht, die Meldepause auf
     * null, der Namensrueckfall halbiert - liessen diese Tafel und 31r GRUEN und
     * machten nur die Durchlaufproben rot. Umgekehrt sieht der Durchlauf nicht,
     * ob ein Zugang die Wache ueberhaupt noch ruft. Zwei Fragen, zwei Riegel.
     */
    private static final List<String> DROSSEL_UND_BALKEN_IN_SCHUTZWACHE = List.of(
            "letzteMeldung.get <- spieler",
            "letzteMeldung.put <- spieler",
            "letzteMeldung.remove <- ereignis.getPlayer()",
            "spieler liest grund");

    /**
     * Ein Sendeort mit seinem Empfaenger: der Aufruf einer Zeilen-Methode, und an wen
     * die Liste geht.
     *
     * <p>{@code [^;]} und nicht {@code .}: So kann ein Treffer keine zwei Anweisungen
     * ueberspannen, und ein Aufruf ohne eigenes {@code forEach} - etwa der von
     * {@code niemandFragtZeilen} innerhalb von {@code lehneAbZeilen} - wird nicht dem
     * naechsten Sendeort zugeschlagen.
     */
    private static final Pattern SENDEPAAR = Pattern.compile(
            "(\\w+Zeilen)\\s*\\([^;]*?\\.forEach\\((\\w+)::sendMessage\\)");

    /** Ein echter Sendeaufruf - nicht die Erwaehnung in einem Kommentar. */
    private static final Pattern SENDEWEG = Pattern.compile(
            "[.]send(Message|ActionBar)\\(|::send(Message|ActionBar)");

    private static final Pattern FARBE = Pattern.compile("NamedTextColor|TextColor");

    /**
     * Ein Farbtag als Zeichen im Programm - nicht der Name einer Adventure-Klasse.
     *
     * <p><b>Die DRITTE Frage neben {@link #FARBE} und {@link #MINIMESSAGE_LESEN}, und
     * sie stand bis zum 05.11.2026 offen.</b> Ein {@code "<green>" + name} nennt keine
     * Adventure-Klasse und liest keinen Satz - beide Muster sehen es nicht. Gemessen mit
     * einem Eingriff genau dieser Form am Wert von {@link Schutztext}: 852 Proben,
     * 0 rot.
     *
     * <p>Im Spiel ist der Schaden sichtbar. Ein Wert geht ROH als Blatt in den Satz und
     * wird nicht ein zweites Mal gelesen - das ist so gewollt und in {@code Sprache}
     * begruendet, weil sonst ein {@code <red>} aus einer Spielereingabe wirklich rot
     * ankaeme. Die Kehrseite: Das Tag steht dem Spieler woertlich im Handbalken,
     * {@code Diese Parzelle gehoert <green>Bert</green>}.
     *
     * <p>Gesucht werden nur die Namen, die MiniMessage als Farbe oder Schriftform kennt,
     * dazu die Hexform und die zwei verbotenen Tags. Darum trifft es weder
     * {@code <ziel>} in einem Hilfetext noch {@code <p>} im Javadoc - Kommentare liest
     * {@link Quellen#text} ohnehin nicht mit, und genau darauf beruht die enge Menge.
     */
    private static final Pattern FARBTAG_IM_SATZ = Pattern.compile(
            "<(?:black|dark_blue|dark_green|dark_aqua|dark_red|dark_purple|gold|gray"
                    + "|dark_gray|blue|green|aqua|red|light_purple|yellow|white|bold"
                    + "|italic|underlined|strikethrough|obfuscated"
                    // Die acht Rollen der Farbwelt [21.11.2026]. Ohne sie waere genau
                    // der Fehler, gegen den diese Tafel gebaut ist, ab heute wieder
                    // unsichtbar: Ein "<warnung>" + name im Programm nennt keine
                    // Adventure-Klasse und liest keinen Satz - nur dieses Muster sieht
                    // es. Die Namen kommen aus Farbtafel.ROLLEN und sind hier
                    // ausgeschrieben, weil ein Muster kein Java ausfuehrt; die Tafel
                    // 31dd haelt beide Listen gegeneinander.
                    + "|fliesstext|betont|kopf|geld|warnung|bestaetigung|hinweis"
                    + "|gedaempft)>"
                    + "|<#[0-9a-fA-F]{6}>"
                    + "|<(?:click|hover|gradient|rainbow)[:>]");

    /**
     * Das LESEN eines Satzes aus MiniMessage - nicht die Farbe darin.
     *
     * <p>Zwei Fragen und darum zwei Muster: {@link #FARBE} bewacht den Namen einer
     * Adventure-Klasse, dieses hier die Stelle, an der aus Text ein Satz wird. Gemessen
     * am 05.11.2026 liess sich das auseinanderhalten - ein handgeschriebenes
     * {@code Sprache.MINIMESSAGE.deserialize("<yellow>...</yellow>")} mitten in
     * {@code Reise} liess {@link #FARBE} kalt, weil darin kein
     * {@code NamedTextColor} steht, und der ganze Lauf blieb gruen.
     *
     * <p><b>Das ist der Riegel gegen den stummen Rueckfall.</b> Wer einen Satz wieder
     * selbst schreibt und den Aufruf von {@code sprache.bau} daneben stehen laesst,
     * taeuscht jede Zaehltafel: Der Schluessel ist weiter genannt, die Zahlen stimmen,
     * die Bildproben sind gruen, weil der Text zeichengleich ist - und der Betreiber
     * aendert seine {@code sprache.yml}, ohne dass im Spiel etwas geschieht. Einen
     * Satz bauen kann man aber nicht, ohne ihn zu lesen.
     *
     * <p><b>Das {@code deserialize} traegt eine KLAMMER</b>, und die ist am 08.11.2026
     * nachgetragen worden: Ohne sie traf das Muster auch
     * {@code ItemStack.deserializeBytes} in {@code Ladenware} - ein Zufallstreffer, der
     * nichts mit MiniMessage zu tun hat. Die Datei auszunehmen waere der falsche Weg
     * gewesen: Eine ausgenommene Datei ist fuer immer blind, auch wenn dort eines Tages
     * wirklich ein Satz gebaut wird. MiniMessage heisst die Methode
     * {@code deserialize(String)}, Bukkit nennt sie {@code deserializeBytes} - die
     * Klammer trennt beide genau.
     */
    // [A43n] Geschaerft statt ausgenommen: Der Schildtext im Blockbuch liest eine
    // JSON-Komponente des SPIELS zurueck (JSONComponentSerializer.json().deserialize),
    // keinen Satz - genau diese eine Form zaehlt nicht.
    private static final Pattern MINIMESSAGE_LESEN = Pattern.compile(
            "MiniMessage|(?<!JSONComponentSerializer\\.json\\(\\)\\.)deserialize\\(");

    @Test
    @DisplayName("31w - das Plugin stellt den LADENSCHUTZ ein, nicht die leere Regel")
    void pluginStelltDenLadenschutzEin() {
        // Befund der Einspritzungskampagne vom 08.11.2026: Der Tausch von
        // new Ladenschutz(...) gegen Schutzwache.KEINE_ORTSREGEL in FreimarkenPlugin
        // liess alle 2064 Proben gruen - und im Spiel waere damit JEDER Laden offen,
        // ohne dass irgendetwas auffaellt. Das Plugin startet in keiner Probe, also ist
        // der Quelltext das einzige, was diese Zeile halten kann.
        //
        // Festgehalten wird der TEXT und keine Zahl: Eine Zaehltafel laesst sich
        // hochdrehen, und bei einer Fluchtfolge wird sie blind.
        // Quellen.text liest OHNE Kommentare - genau richtig: Ein Name, der nur in
        // einem Javadoc steht, ist keine Verdrahtung.
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "FreimarkenPlugin.java nicht gefunden - dann prueft diese Probe"
                                + " nichts")));

        assertTrue(plugin.contains("new Ladenschutz(ladenverzeichnis, mietablage,"),
                "FreimarkenPlugin muss den Ladenschutz an die Schutzwache geben -"
                        + " sonst ist in der Markthalle jede Hand erlaubt");
        // Die andere Haelfte, und sie ist der eigentliche Fang: Die leere Regel darf dort
        // NICHT stehen. Ohne diese Zeile waere der Tausch unsichtbar.
        assertFalse(plugin.contains("KEINE_ORTSREGEL"),
                "KEINE_ORTSREGEL ist die Antwort fuer einen Server OHNE Markthalle -"
                        + " dieser hat eine");
        // Und der Handelsklick: Seit dem 08.11.2026 steht hier der ECHTE, und die
        // Zusage ist umgedreht - KEIN_HANDEL darf NICHT mehr dastehen. Waere diese
        // Zeile beim Umbau einfach geloescht worden, bewachte nichts mehr, dass
        // die Tuer verdrahtet ist.
        assertFalse(plugin.contains("Schutzwache.KEIN_HANDEL"),
                "KEIN_HANDEL ist die Antwort fuer einen Server OHNE Kistenshops -"
                        + " dieser hat sie");
        // Das FELD wird beim Aufruf gelesen und nicht beim Bauen, und das ist eine
        // Notwendigkeit: Der Shopklick entsteht erst in richteShopsEin, weil sein
        // Shopzugriff diese Wache braucht. Ein Zirkel, den nur ein spaet gelesenes
        // Feld aufloest - und ein null darin heisst nein, also gilt bei stummer
        // Datenbank genau das, was die Startmeldung dort verspricht.
        assertTrue(plugin.contains("shopklick != null"),
                "die Tuer muss das FELD lesen - ein beim Bauen uebergebener"
                        + " Shopklick waere ein Zirkel, und ein null darin wuerfe"
                        + " bei jedem Klick");
        assertTrue(plugin.contains("shopklick = new Shopklick("),
                "und er muss auch gesetzt werden - sonst ist die Tuer fuer immer"
                        + " zu");
    }

    @Test
    @DisplayName("31x - beimKlicken RUFT die Handelstuer, bevor es den Besitz fragt")
    void beimKlickenRuftDieHandelstuer() {
        // Die letzte der einundzwanzig Einspritzungen vom 08.11.2026, die durchlief:
        // Die BEDINGUNG der Handelstuer ist in SchutzwacheTest 36l geprueft, aber dass
        // beimKlicken sie ueberhaupt ruft, war von nichts gedeckt. Wer den Aufruf
        // wegnimmt, schliesst die Tuer - und sobald es Kistenshops gibt, kauft dann
        // niemand mehr im Laden eines anderen.
        //
        // <b>Das ist eine TEXTPRUEFUNG und keine Verhaltensprobe</b>, und das ist
        // benannt statt verschwiegen: beimKlicken durchlaufen heisst, ein
        // PlayerInteractEvent mit einem Block zu bauen, fuer den tatAn eine Tat nennt -
        // und das braucht von der Serverprobe Antworten auf getState, getBlockData und
        // die Blockgruppen, die heute keine andere Probe verlangt.
        //
        // EINE ZUSAGE JE ZWEIG [08.11.2026], und das ist der Befund an dieser Probe
        // selbst: Ein blosses contains war vom Rechtsklick-Aufruf erfuellt und blieb
        // gruen, auch wenn der Linksklick-Aufruf fehlte oder wieder verschwand. Genau
        // das ist derselbe Mangel wie bei contains("B 100") in der Sprachdatei - eine
        // Textsuche, die nicht sagt, WO der Text steht, bewacht den zweiten Ort nicht.
        //
        // Der Linksklick ist der teurere der zwei: Lumias VERKAUF ist ein Linksklick,
        // und ein Schild ist heikel. Ohne die Tuer dort wird jeder Verkauf auf fremdem
        // Grund und in jeder Markthalle vom Bauschutz abgewiesen - also genau dort, wo
        // Kistenshops stehen.
        String wache = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("Schutzwache.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "Schutzwache.java nicht gefunden - dann prueft diese Probe"
                                + " nichts")));
        String aufruf = "alsHandelDurchlassen(handel, ereignis.getPlayer(), block)";
        int links = wache.indexOf("Action.LEFT_CLICK_BLOCK");
        int rechts = wache.indexOf("Action.RIGHT_CLICK_BLOCK");
        assertTrue(links > 0 && rechts > links,
                "die zwei Klickzweige muessen in dieser Reihenfolge stehen - sonst"
                        + " schneidet diese Probe an der falschen Stelle: links=" + links
                        + ", rechts=" + rechts);

        assertTrue(wache.substring(links, rechts).contains(aufruf),
                "der LINKSKLICK-Zweig muss die Handelstuer rufen - sonst kann niemand"
                        + " auf fremdem Grund verkaufen, und das ist Lumias ganzer"
                        + " Verkauf");
        assertTrue(wache.substring(rechts).contains(aufruf),
                "der RECHTSKLICK-Zweig muss sie auch rufen - sonst kauft niemand im"
                        + " fremden Laden");
        // Und GENAU zweimal: Ein dritter Aufruf waere ein Zweig, der sich seine eigene
        // Tuerbedingung gebaut hat.
        assertEquals(2, wache.split(java.util.regex.Pattern.quote(aufruf), -1).length - 1,
                "die Tuer wird genau zweimal gerufen - einmal je Klickrichtung");
    }

    @Test
    @DisplayName("32 - die Quellen wurden ueberhaupt gefunden")
    void quellenWurdenGefunden() {
        // Ohne diese Probe laufen die drei Tore leer durch und sind gruen, ohne etwas
        // gesehen zu haben.
        assertNotNull(Quellen.ordner(), "der Quellordner wurde nicht gefunden - die drei"
                + " Tore darueber waeren damit gruen, ohne etwas geprueft zu haben");
        List<Path> dateien = Quellen.alle();
        assertFalse(dateien.isEmpty());
        assertTrue(dateien.stream().anyMatch(pfad
                        -> pfad.getFileName().toString().equals("ParzellenBefehle.java")),
                "die groesste Sendeklasse des Projekts fehlt in der Liste");
    }

    @Test
    @DisplayName("30 - jeder Schluessel wird irgendwo benutzt")
    void jederSchluesselWirdGesendet() {
        // Gesucht wird die QUALIFIZIERTE Nennung, also BundSatz.BEFEHL_MARK und nicht
        // bloss BEFEHL_MARK: Ein nackter Konstantenname traefe auch gewoehnlichen Text.
        Set<String> ohneNennung = new TreeSet<>();
        for (Satz satz : Sprachschluessel.alle()) {
            String bereich = ((Enum<?>) satz).getDeclaringClass().getSimpleName();
            String eigenerBereich = bereich + ".java";
            String marke = bereich + "." + ((Enum<?>) satz).name();
            boolean gefunden = false;
            for (Path datei : Quellen.alle()) {
                String name = datei.getFileName().toString();
                // Die eigene Aufzaehlung zaehlt nicht - dort steht der Schluessel nur
                // deshalb, weil es ihn gibt. Sprachschluessel und Sprachstand zaehlen
                // ebenfalls nicht: Dort bescheinigten sich die mechanischen Familien
                // selbst.
                if (name.equals(eigenerBereich) || name.equals("Sprachschluessel.java")
                        || name.equals("Sprachstand.java")) {
                    continue;
                }
                if (Quellen.text(datei).contains(marke)) {
                    gefunden = true;
                    break;
                }
            }
            if (!gefunden) {
                ohneNennung.add(satz.pfad());
            }
        }
        // assertEquals auf die MENGE: Erlaubt ist genau die eine Familie, deren Pfad
        // mechanisch aus einem Aufzaehlungsnamen entsteht und die darum nirgends
        // namentlich getippt wird. Was sie wirklich deckt, ist SendewegTest - dort geht
        // jeder Buchungsgrund durch die echte Zeile. Wird ein weiterer Satz
        // selbstbescheinigend, ist diese Probe rot.
        // Die Differenz VOR dem Vergleich: Ein assertEquals auf zwei Mengen von ueber
        // zwanzig Pfaden ist im Terminal abgeschnitten, und der Schuldige steht dann
        // irgendwo in der Mitte. Nach dem Nachzug von Schritt 5 traegt diese Probe mehr
        // Gewicht als vorher: Sie ist fuer die Saetze ohne durchlaufende Probe der eine
        // Waechter dafuer, dass der Schluessel ueberhaupt benutzt wird.
        Set<String> erlaubt = new TreeSet<>(Sprachschluessel.familienDeckung());
        Set<String> ueberzaehlig = new TreeSet<>(ohneNennung);
        ueberzaehlig.removeAll(erlaubt);
        assertEquals(erlaubt, ohneNennung, "nirgends im Programm genannt und nicht"
                + " erlaubt: " + ueberzaehlig + " - ein Satz, den kein Zweig holt,"
                + " steht in der Sprachdatei und wirkt nicht.");
    }

    @Test
    @DisplayName("31 - Farbe steht nur noch in DIESEN Dateien")
    void farbeNurNochInDiesenDateien() {
        assertEquals(FARBE_ERLAUBT, dateienMit(FARBE));
    }

    @Test
    @DisplayName("31q - ein Satz wird nur noch in DIESEN Dateien gelesen")
    void minimessageNurNochInDiesenDateien() {
        assertEquals(MINIMESSAGE_ERLAUBT, dateienMit(MINIMESSAGE_LESEN));
    }

    @Test
    @DisplayName("31t - ein Farbtag steht als Zeichen nur noch in DIESER Datei")
    void farbtagAlsZeichenNurNochInDieserDatei() {
        assertEquals(FARBTAG_ERLAUBT, dateienMit(FARBTAG_IM_SATZ), "Ein Farbtag in"
                + " einem WERT wirkt nicht - er steht dem Spieler woertlich da. Farbe"
                + " gehoert in den Satz in der Sprachdatei, nicht an den Wert im"
                + " Programm.");
    }

    @Test
    @DisplayName("31b - gesendet wird nur noch in DIESEN Dateien")
    void sendenNurNochInDiesenDateien() {
        assertEquals(SENDEN_ERLAUBT, dateienMit(SENDEWEG));
    }

    @Test
    @DisplayName("31c - jede sendende Datei sendet genau so oft wie festgenagelt")
    void jedeDateiSendetGenauSoOft() {
        Map<String, Integer> gezaehlt = new TreeMap<>();
        for (Path datei : Quellen.alle()) {
            int anzahl = treffer(SENDEWEG, Quellen.text(datei));
            if (anzahl > 0) {
                gezaehlt.put(datei.getFileName().toString(), anzahl);
            }
        }
        // assertEquals auf die TAFEL und nicht je Datei: Eine Zahl zu klein ist eine
        // weggefallene Sendung, eine Zahl zu gross eine verdoppelte oder neue, und ein
        // fehlender Eintrag eine Datei, die ueberhaupt nicht mehr sendet.
        assertEquals(new TreeMap<>(SENDESTELLEN), gezaehlt, "Jede Sendestelle ist eine"
                + " sichtbare Entscheidung. Faellt eine weg, liest der Spieler an dieser"
                + " Stelle GAR NICHTS, und ohne diese Tafel bleibt der ganze Lauf gruen.");
    }

    @Test
    @DisplayName("31d - jede Zeilen-Methode wird genau so oft aufgerufen")
    void jedeZeilenmethodeWirdGenauSoOftAufgerufen() {
        String quelle = Quellen.text(datei("ParzellenBefehle.java"));
        Map<String, Integer> gezaehlt = new TreeMap<>();
        var deklaration = ZEILENMETHODE.matcher(quelle);
        while (deklaration.find()) {
            String name = deklaration.group(1);
            // Minus eins: die Deklaration selbst. Die Ruecksicht auf das Zeichen davor
            // haelt gruppenbodenZeilen von bodenZeilen getrennt.
            gezaehlt.put(name, treffer(Pattern.compile(
                    "(?<![\\w$.])" + name + "\\s*\\("), quelle) - 1);
        }
        assertTrue(gezaehlt.size() > 20, "die Suche hat die reinen Methoden nicht"
                + " gefunden - dann waere diese Tafel gruen, ohne etwas gesehen zu haben:"
                + " " + gezaehlt.keySet());
        assertEquals(new TreeMap<>(AUFRUFE_IN_PARZELLENBEFEHLE), gezaehlt,
                "Welche Methode ein Zweig waehlt, prueft sonst nichts: SendewegTest ruft"
                        + " sie unmittelbar auf. Eine Zahl auf 0 heisst, der Zweig schreibt"
                        + " den Satz jetzt selbst; eine Zahl zu hoch heisst, er waehlt sie"
                        + " an einer Stelle, an der ein anderer Satz hingehoert.");
    }

    @Test
    @DisplayName("31e - jede Zeilen-Methode von /tpa geht an den richtigen Spieler")
    void jedeZeilenmethodeGehtAnDenRichtigenSpieler() {
        String quelle = Quellen.text(datei("AnfragenBefehle.java"));
        List<String> gefunden = new ArrayList<>();
        var paar = SENDEPAAR.matcher(quelle);
        while (paar.find()) {
            gefunden.add(paar.group(1) + " -> " + paar.group(2));
        }
        // Die LISTE in Quellreihenfolge und keine Menge: Ein verdoppelter Sendeort und
        // zwei getauschte Empfaenger bleiben in einer Menge beide gruen.
        assertEquals(SENDEPAARE_IN_ANFRAGENBEFEHLE, gefunden, "Zwei Empfaenger in einem"
                + " Zweig: SendewegTest ruft die reinen Methoden auf und sieht nicht, WER"
                + " die Liste bekommt. Vertauscht, liest der Fragende die Zeile des"
                + " Angefragten - und umgekehrt.");
    }

    @Test
    @DisplayName("31f - jede Absage von /freimarken spielzeit wird genau so oft gerufen")
    void jedeAbsageDerSpielzeitWirdGenauSoOftAufgerufen() {
        String quelle = Quellen.text(datei("SpielzeitBefehle.java"));
        Map<String, Integer> gezaehlt = new TreeMap<>();
        var deklaration = ZEILENMETHODE.matcher(quelle);
        while (deklaration.find()) {
            String name = deklaration.group(1);
            // Minus eins: die Deklaration selbst - genau wie in 31d.
            gezaehlt.put(name, treffer(Pattern.compile(
                    "(?<![\\w$.])" + name + "\\s*\\("), quelle) - 1);
        }
        assertFalse(gezaehlt.isEmpty(), "die Suche hat die reinen Absagen nicht gefunden -"
                + " dann waere diese Tafel gruen, ohne etwas gesehen zu haben");
        assertEquals(new TreeMap<>(AUFRUFE_IN_SPIELZEITBEFEHLE), gezaehlt,
                "Ein handgeschriebener Satz anstelle des Aufrufs laesst die 4 in"
                        + " SENDESTELLEN unveraendert und nennt keine Farbe, und die"
                        + " Bildproben rufen die reine Methode auf, die noch dasteht -"
                        + " dann aendert der Betreiber den Satz in sprache-vorlage.yml,"
                        + " und im Spiel aendert sich nichts.");
    }

    @Test
    @DisplayName("31g - jede Satzmethode von Spielzeittext wird genau so oft gerufen")
    void jedeSatzmethodeVonSpielzeittextWirdGenauSoOftAufgerufen() {
        assertEquals(new TreeMap<>(AUFRUFE_VON_SPIELZEITTEXT),
                zaehleSatzmethoden("Spielzeittext.java"),
                "Keine dieser Methoden sendet selbst, also sagt SENDESTELLEN ueber sie"
                        + " nichts: Ein weggelassener Aufruf laesst jede Zahl dort"
                        + " unveraendert, und der Spieler liest die Zeile einfach nicht"
                        + " mehr. Eine Zahl zu hoch heisst, ein Satz steht an einer"
                        + " Stelle, an der ein anderer hingehoert.");
    }

    @Test
    @DisplayName("31h - jeder Zweig von /freimarken spielzeit nimmt seine eigene"
            + " Ueberschrift")
    void jederZweigNimmtSeineEigeneUeberschrift() {
        String quelle = Quellen.text(datei("SpielzeitBefehle.java"));
        List<String> namen = new ArrayList<>();
        List<Integer> anfaenge = new ArrayList<>();
        var zweig = ANZEIGEZWEIG.matcher(quelle);
        while (zweig.find()) {
            namen.add(zweig.group(1));
            anfaenge.add(zweig.start());
        }
        assertFalse(namen.isEmpty(), "die Suche hat die Anzeigezweige nicht gefunden -"
                + " dann waere diese Probe gruen, ohne etwas gesehen zu haben");
        // Abschnittsweise und nicht mit einem Muster ueber beides: Ein Regex, der von der
        // Deklaration bis zur Ueberschrift laeuft, ueberspannt den naechsten Zweig, sobald
        // einer seine Ueberschrift verliert - und schreibt sie dann dem falschen zu.
        List<String> gefunden = new ArrayList<>();
        for (int i = 0; i < namen.size(); i++) {
            int bis = i + 1 < anfaenge.size() ? anfaenge.get(i + 1) : quelle.length();
            var kopf = UEBERSCHRIFT.matcher(quelle.substring(anfaenge.get(i), bis));
            if (kopf.find()) {
                gefunden.add(namen.get(i) + " -> " + kopf.group(1));
            }
        }
        // Die LISTE in Quellreihenfolge und keine Menge: Genau der Tausch, den diese
        // Probe faengt, laesst die Menge unveraendert.
        assertEquals(KOPFPAARE_IN_SPIELZEITBEFEHLE, gefunden, "Vertauscht, liest wer"
                + " /freimarken spielzeit tippt seinen eigenen Namen in der Ueberschrift"
                + " - und wer nach einem anderen fragt, liest Deine Spielzeit ueber"
                + " fremden Zahlen. Die Zahlen in AUFRUFE_VON_SPIELZEITTEXT bleiben dabei"
                + " beide 1, und die Bildproben geben die Ueberschrift selbst herein.");
    }

    @Test
    @DisplayName("31i - jede Methode der Naht von Reise wird genau so oft gerufen")
    void jedeNahtmethodeVonReiseWirdGenauSoOftAufgerufen() {
        assertEquals(new TreeMap<>(AUFRUFE_IN_REISE), nahtaufrufe("Reise.java"),
                "Eine Zahl auf 0 heisst, der Zweig schreibt den Satz wieder selbst ODER"
                        + " der Aufruf ist ganz weggefallen - und im zweiten Fall liest"
                        + " der Spieler GAR NICHTS, waehrend die Zahl in SENDESTELLEN bei"
                        + " 7 bleibt, weil das forEach innerhalb der Sendemethode steht."
                        + " Die 2 bei hindernisZeilen ist kein Versehen: Reise.pruefe"
                        + " laeuft zweimal, vor der Wartezeit und wenn es losgeht."
                        + " Welche der zwei weggefallen ist, sagt diese Tafel NICHT -"
                        + " beide ergeben hindernisZeilen=1; faellt die zweite weg,"
                        + " prueft die Reise den Zielort nicht mehr, nachdem drei"
                        + " Sekunden vergangen sind.");
    }

    @Test
    @DisplayName("31j - jede Methode der Naht von Aufwaermzeit wird genau so oft gerufen")
    void jedeNahtmethodeVonAufwaermzeitWirdGenauSoOftAufgerufen() {
        assertEquals(new TreeMap<>(AUFRUFE_IN_AUFWAERMZEIT),
                nahtaufrufe("Aufwaermzeit.java"), "Dieselbe Fehlerklasse wie in 31i:"
                        + " Eine 0 heisst, der Zweig schreibt den Satz wieder selbst"
                        + " ODER der Aufruf ist ganz weggefallen - WELCHER Eintrag es"
                        + " ist, steht im Vergleich darunter und nicht in diesem Satz."
                        + " Keine andere Probe wird dabei rot.");
    }

    @Test
    @DisplayName("31n - jede Methode der Naht von WarpBefehle wird genau so oft gerufen")
    void jedeNahtmethodeVonWarpBefehlenWirdGenauSoOftAufgerufen() {
        assertEquals(new TreeMap<>(AUFRUFE_IN_WARPBEFEHLE),
                nahtaufrufe("WarpBefehle.java"), "Die Zahl in SENDESTELLEN ist fuer diese"
                        + " Datei von 6 auf 3 gefallen, weil zwei Gruppen von Zeilen zu je"
                        + " einem Schluessel mit Umbruchmarken geworden sind. Eine 3"
                        + " bleibt aber eine 3, wenn ein Zweig wieder sein eigenes"
                        + " Component.text schreibt - dann steht hier eine 0, und der"
                        + " Betreiber aendert seine Zeile in der Sprachdatei, waehrend im"
                        + " Spiel nichts geschieht.");
    }

    @Test
    @DisplayName("31o - jede Methode der Naht von RueckwegBefehle wird genau so oft"
            + " gerufen")
    void jedeNahtmethodeVonRueckwegBefehlenWirdGenauSoOftAufgerufen() {
        assertEquals(new TreeMap<>(AUFRUFE_IN_RUECKWEGBEFEHLE),
                nahtaufrufe("RueckwegBefehle.java"), "letzterOrtWort ist der Grund fuer"
                        + " diese Tafel: Es sendet nichts, also sagt SENDESTELLEN (1,"
                        + " vorher wie nachher) darueber nichts, und das Sendemuster"
                        + " sieht es nicht. Faellt sein Aufruf weg, steht die Aufschrift"
                        + " dein letzter Ort wieder als Zeichenkette im Programm.");
    }

    @Test
    @DisplayName("31p - jeder Zweig von Reise ruft seinen eigenen Sendeweg")
    void jederZweigRuftSeinenEigenenSendeweg() {
        String quelle = Quellen.text(datei("Reise.java"));
        List<String> gefunden = new ArrayList<>();
        var paar = ZWEIGWACHE.matcher(quelle);
        while (paar.find()) {
            gefunden.add(paar.group(1) + " -> sende" + paar.group(2));
        }
        // Die LISTE in Quellreihenfolge und keine Menge: Genau der Tausch, den diese
        // Probe faengt, laesst die Menge unveraendert.
        assertEquals(ZWEIGPAARE_IN_REISE, gefunden, "Vertauscht liest ein Spieler, der"
                + " schon in der Zielwelt steht, den Satz fuer den kaputten"
                + " Erscheinungspunkt - und der echte Betreiberfehler meldet sich als"
                + " Du bist schon in der Welt kornmark, sodass ihn niemand mehr meldet. Die"
                + " Zahlen in AUFRUFE_IN_REISE bleiben dabei alle gleich: gerufen wird"
                + " jeder Sendeweg weiter genau einmal.");
    }

    @Test
    @DisplayName("31k - jede Wache von Reise waehlt ihr eigenes Hindernis")
    void jedeWacheWaehltIhrEigenesHindernis() {
        String quelle = Quellen.text(datei("Reise.java"));
        List<String> gefunden = new ArrayList<>();
        var paar = HINDERNISWACHE.matcher(quelle);
        while (paar.find()) {
            gefunden.add(paar.group(1) + " -> " + paar.group(2));
        }
        // Die LISTE in Quellreihenfolge und keine Menge: Eine Menge waere auch dann
        // vollstaendig, wenn eine Wache zweimal dastuende und eine andere gar nicht.
        assertEquals(HINDERNISPAARE_IN_REISE, gefunden, "Vertauscht liest ein Spieler,"
                + " der einen Ort jenseits der Weltgrenze anspringt, der Ort liege"
                + " ausserhalb der Welthoehe - die zwei Saetze teilen 57 Zeichen und"
                + " unterscheiden sich in einem Wort. Die Zahlen in AUFRUFE_IN_REISE"
                + " bleiben dabei gleich, und SendewegTest 33ac geht die Aufzaehlung"
                + " durch und sieht die Bedingung gar nicht.");
    }

    @Test
    @DisplayName("31l - jedes Ereignis der Aufwaermzeit gibt seinen eigenen Abbruchgrund")
    void jedesEreignisGibtSeinenEigenenAbbruchgrund() {
        String quelle = Quellen.text(datei("Aufwaermzeit.java"));
        List<String> namen = new ArrayList<>();
        List<Integer> anfaenge = new ArrayList<>();
        var zweig = ABBRUCHZWEIG.matcher(quelle);
        while (zweig.find()) {
            namen.add(zweig.group(1));
            anfaenge.add(zweig.start());
        }
        // Das Abmelden MUSS mitgelesen werden, denn die zweite Zusage dieser Probe ist,
        // dass es stumm bleibt. Ohne diese Zeile waere eine Suche, die es uebersieht,
        // gruen - und ein dort neu hinzugefuegter Grund fiele niemandem auf.
        assertTrue(namen.contains("beimAbmelden"), "die Suche hat das Abmelden nicht"
                + " gefunden - dann sagt diese Probe nichts darueber, dass es stumm"
                + " bleibt: " + namen);
        // Abschnittsweise und nicht mit einem Muster ueber alles, genau wie in 31h: Ein
        // Regex von der Deklaration bis zur Wahl ueberspannt den naechsten Zweig, sobald
        // einer seine Wahl verliert - und schreibt sie dann dem falschen zu.
        List<String> gefunden = new ArrayList<>();
        for (int i = 0; i < namen.size(); i++) {
            int bis = i + 1 < anfaenge.size() ? anfaenge.get(i + 1) : quelle.length();
            var wahl = ABBRUCHWAHL.matcher(quelle.substring(anfaenge.get(i), bis));
            if (wahl.find()) {
                gefunden.add(namen.get(i) + " -> " + wahl.group(1));
            }
        }
        assertEquals(ABBRUCHPAARE_IN_AUFWAERMZEIT, gefunden, "Zwei Paare bei drei"
                + " Zweigen: Vertauscht liest ein geschlagener Spieler Bewegt und sucht"
                + " den Fehler in seiner Steuerung. Ein DRITTES Paar heisst, dass das"
                + " Abmelden jetzt eine Meldung schickt - an einen Spieler, der nicht"
                + " mehr da ist.");
    }

    @Test
    @DisplayName("31m - bei /tpaccept reist der eine, und genannt wird der andere")
    void derReisendeUndDerGenannteSindNichtVertauscht() {
        String quelle = Quellen.text(datei("AnfragenBefehle.java"));
        List<String> gefunden = new ArrayList<>();
        // Erst die RICHTUNG, dann die Reise - in dieser Reihenfolge stehen sie auch im
        // Quelltext. Der Aufruf allein genuegt nicht: Dreht man die zwei Ternaere,
        // bleibt er buchstaeblich derselbe.
        var richtung = REISERICHTUNG.matcher(quelle);
        while (richtung.find()) {
            gefunden.add(richtung.group(1) + " = annehmerWandert ? "
                    + richtung.group(2) + " : " + richtung.group(3));
        }
        var paar = REISEPAAR.matcher(quelle);
        while (paar.find()) {
            gefunden.add(paar.group(1) + " reist, Ort von " + paar.group(2)
                    + ", Name von " + paar.group(3));
        }
        assertEquals(3, gefunden.size(), "gesucht werden DREI Stellen - die zwei"
                + " Ternaere, die die Richtung ausrechnen, und der Aufruf, der sie"
                + " benutzt. Fehlt eine, hat ein Muster sie nicht gefunden, und dann"
                + " waere diese Probe gruen, ohne sie gesehen zu haben. Ist der Code"
                + " umgestellt worden, gehoert das Muster nachgezogen und nicht die"
                + " Probe gestrichen.");
        assertEquals(REISEPAARE_IN_ANFRAGENBEFEHLE, gefunden, "Gesendet wird an den"
                + " WANDERNDEN, genannt wird der Name des BLEIBENDEN. Vertauscht liest"
                + " Anna ihren eigenen Namen in Reiseziel ...: Nach 3 Sekunden - und"
                + " teleportiert wird der falsche Spieler. Keine Zaehltafel sieht das:"
                + " fuehre wird weiter genau einmal gerufen.");
    }

    @Test
    @DisplayName("31r - jede Wache der Schutzwache waehlt ihren eigenen Handbalken")
    void jedeWacheDerSchutzwacheWaehltIhrenHandbalken() {
        String quelle = Quellen.text(datei("Schutzwache.java"));
        List<String> gefunden = new ArrayList<>();
        // Drei Muster fuer drei Formen, in der Reihenfolge des Quelltextes: die eine
        // Wache mit einem if, der Ternaer mit seinen ZWEI Antworten und der Satz mit
        // dem fremden Namen. Ein Muster ueber alles koennte den Ternaer nicht in zwei
        // Zeilen zerlegen - und genau dort sass in Schritt 5 der gruene Tausch.
        var weg = WEGWACHE.matcher(quelle);
        while (weg.find()) {
            gefunden.add(weg.group(1) + " -> " + weg.group(2));
        }
        var grenze = GRENZWACHE.matcher(quelle);
        while (grenze.find()) {
            gefunden.add(grenze.group(1) + "/dann -> " + grenze.group(2));
            gefunden.add(grenze.group(1) + "/sonst -> " + grenze.group(3));
        }
        var fremd = EIGENTUEMERWACHE.matcher(quelle);
        while (fremd.find()) {
            gefunden.add(fremd.group(1) + " <- " + fremd.group(2) + "()");
        }
        // Die Zahl eigens, wie in 31m: Findet ein Muster seine Form nicht mehr, waere
        // der Vergleich darunter zwar auch rot - die Meldung sagte aber nicht, dass ein
        // MUSTER nachzuziehen ist und nicht das Programm.
        assertEquals(4, gefunden.size(), "gesucht werden VIER Stellen - die Wegwache,"
                + " die zwei Seiten des Grenzternaers und der Satz mit dem fremden"
                + " Namen. Fehlt eine, hat ein Muster sie nicht gefunden; dann gehoert"
                + " das Muster nachgezogen und nicht die Probe gestrichen. Fehlt die"
                + " LETZTE Zeile, kann es auch umgekehrt sein: Dann steht im Programm"
                + " statt eigentuemer() etwas anderes - etwa der Leser -, und dann"
                + " gehoert das PROGRAMM geaendert und nicht dieses Muster. GEMESSEN am"
                + " 05.11.2026 mit genau diesem Eingriff: " + gefunden);
        // Die LISTE in Quellreihenfolge und keine Menge: Genau der Tausch, den diese
        // Probe faengt, laesst die Menge unveraendert.
        //
        // Was diese Probe NICHT deckt, und das ist gemessen: Zeigt der Koerper einer
        // Methode in Schutztext auf den falschen Schluessel, bleibt die Wahl hier
        // richtig. Diese NAHTLAGE haelt SendewegTest 33aj, das die vier Wortlaute
        // einzeln ruft und ihr Bild liest. Probe 30 wird dabei mit rot, sagt aber nur
        // die Folge (ein Schluessel wird nirgends mehr geholt) und nicht die Ursache.
        assertEquals(WACHENPAARE_IN_SCHUTZWACHE, gefunden, "Vier Wortlaute gehen durch"
                + " EINE Sendestelle, also bleibt SENDESTELLEN bei einer Eins, was auch"
                + " vertauscht wird. Vertauscht liest ein Spieler auf einer freien"
                + " Parzelle mitten in der Stadt, hier ende die Markstadt - und"
                + " draussen, er solle sie mit /parzelle nehmen holen. Und in der"
                + " letzten Zeile steht die andere Frage: Der genannte Name gehoert dem"
                + " EIGENTUEMER und nicht dem Leser.");
    }

    @Test
    @DisplayName("31s - jedes Ereignis der Ankunftswache waehlt seinen eigenen Satz")
    void jedesEreignisDerAnkunftswacheWaehltSeinenSatz() {
        String quelle = Quellen.text(datei("Ankunftswache.java"));
        List<String> gefunden = new ArrayList<>();
        var paar = ANKUNFTSANLASS.matcher(quelle);
        while (paar.find()) {
            gefunden.add(paar.group(1) + " -> " + paar.group(2));
        }
        // Die Zahl eigens, wie in 31m und 31r: Findet das Muster einen Anlass nicht
        // mehr, waere der Vergleich darunter zwar auch rot - die Meldung sagte aber
        // nicht, dass ein MUSTER nachzuziehen ist und nicht das Programm.
        assertEquals(2, gefunden.size(), "gesucht werden ZWEI Anlaesse - der gesetzte"
                + " Spawnpunkt und die betretene Abenteuerwelt. Fehlt einer, hat das"
                + " Muster ihn nicht gefunden; dann gehoert das Muster nachgezogen und"
                + " nicht die Probe gestrichen: " + gefunden);
        // Die LISTE in Quellreihenfolge und keine Menge: Genau der Tausch, den diese
        // Probe faengt, laesst die Menge unveraendert.
        assertEquals(SENDEPAARE_IN_ANKUNFTSWACHE, gefunden, "Zwei Saetze, zwei"
                + " Sendestellen - und die Zwei in SENDESTELLEN bleibt eine Zwei, was"
                + " auch vertauscht wird. Vertauscht liest ein Spieler, der in einem"
                + " Bett schlaeft, Hier ist Abenteuer - und wer Altfurt betritt, sein"
                + " Spawnpunkt sei nicht gesetzt worden, obwohl er keinen setzen"
                + " wollte.");
    }

    @Test
    @DisplayName("31u - jeder Wachensatz traegt die Art, die sein Sendeweg braucht")
    void jederWachensatzTraegtSeineArt() {
        List<String> gefunden = new ArrayList<>();
        for (WacheSatz satz : WacheSatz.values()) {
            gefunden.add(satz.name() + " -> " + satz.art().name());
        }
        // Die Aufzaehlung selbst und kein Quelltext: Die Art ist eine Zusicherung des
        // Vertrags, und so ist auch eine mehrzeilige Deklaration mitgenommen.
        assertEquals(ARTEN_IN_WACHESATZ, gefunden, "Ein Handbalken nimmt EINE Zeile."
                + " Traegt er Art.SATZ, laedt eine Umbruchmarke darin ohne Klage, und"
                + " die zweite Zeile verschwindet stumm. Umgekehrt wirft eine Chatzeile"
                + " mit Art.HANDBALKEN, sobald sie zwei Zeilen hat - dann liest der"
                + " Spieler an dieser Stelle gar nichts.");
    }

    @Test
    @DisplayName("31v - die Schutzwache drosselt je Spieler und sendet an ihn selbst")
    void dieSchutzwacheDrosseltUndSendetJeSpieler() {
        String quelle = Quellen.text(datei("Schutzwache.java"));
        List<String> gefunden = new ArrayList<>();
        var drossel = DROSSELWACHE.matcher(quelle);
        while (drossel.find()) {
            gefunden.add("letzteMeldung." + drossel.group(1) + " <- "
                    + drossel.group(2));
        }
        var balken = BALKENWACHE.matcher(quelle);
        while (balken.find()) {
            gefunden.add(balken.group(1) + " liest " + balken.group(2));
        }
        // Die Zahl eigens, wie in 31m, 31r und 31s: Findet ein Muster seine Form nicht
        // mehr, sagt die Meldung sonst nicht, dass ein MUSTER nachzuziehen ist.
        assertEquals(4, gefunden.size(), "gesucht werden VIER Stellen - die drei"
                + " Griffe in die Drossel und der Handbalken selbst. Fehlt eine, hat ein"
                + " Muster sie nicht gefunden; dann gehoert das Muster nachgezogen und"
                + " nicht die Probe gestrichen: " + gefunden);
        assertEquals(DROSSEL_UND_BALKEN_IN_SCHUTZWACHE, gefunden, "Die Drossel gilt JE"
                + " SPIELER und der Balken geht an den, dessen Hand abgewiesen wurde."
                + " Eine gemeinsame Drossel macht die Wache fuer alle stumm, sobald"
                + " einer anschlaegt; ein fremder Empfaenger laesst den Abgewiesenen"
                + " ratlos vor einem Block stehen, der nicht bricht.");
    }

    /**
     * Zaehlt die Aufrufe jeder Satzmethode EINER Satzdatei - der eine Zaehler.
     *
     * <p>Drei Tafeln benutzen ihn ({@code Spielzeittext}, {@code Bundtext},
     * {@code Beruftext}), und bis zum 06.11.2026 stand die Schleife dreimal da. Das ist
     * genau die Falle, gegen die diese Tafeln gebaut sind: Die dritte Abschrift bekommt
     * die naechste Verschaerfung nicht mit, und dann zaehlt eine Tafel anders als die
     * anderen zwei.
     *
     * <p>Im eigenen Quelltext steht der Aufruf nackt, auswaerts mit dem Klassennamen
     * davor. Minus eins: die Deklaration selbst. Die Ruecksicht auf das Zeichen VOR dem
     * Namen trennt {@code dauer} von {@code genaueDauer} - sonst stuende die Zahl von
     * {@code dauer} um die Aufrufe der genauen Form zu hoch.
     */
    private static Map<String, Integer> zaehleSatzmethoden(String dateiname) {
        String eigen = Quellen.text(datei(dateiname));
        String klasse = dateiname.substring(0, dateiname.length() - ".java".length());
        Map<String, Integer> gezaehlt = new TreeMap<>();
        var deklaration = SATZMETHODE.matcher(eigen);
        while (deklaration.find()) {
            String name = deklaration.group(1);
            int anzahl = treffer(Pattern.compile(
                    "(?<![\\w$.])" + name + "\\s*\\("), eigen) - 1;
            for (Path andere : Quellen.alle()) {
                if (!andere.getFileName().toString().equals(dateiname)) {
                    anzahl += treffer(Pattern.compile(
                                    klasse + "\\s*[.]\\s*" + name + "\\s*\\("),
                            Quellen.text(andere));
                }
            }
            gezaehlt.put(name, anzahl);
        }
        assertFalse(gezaehlt.isEmpty(), "die Suche hat die Satzmethoden von " + dateiname
                + " nicht gefunden - dann waere diese Tafel gruen, ohne etwas gesehen zu"
                + " haben");
        return gezaehlt;
    }

    @Test
    @DisplayName("31aa - jede Satzmethode von Beruftext wird genau so oft gerufen")
    void jedeSatzmethodeVonBeruftextWirdGenauSoOftAufgerufen() {
        assertEquals(new TreeMap<>(AUFRUFE_VON_BERUFTEXT),
                zaehleSatzmethoden("Beruftext.java"),
                "Beruftext sendet nicht, also sagt SENDESTELLEN ueber seine Methoden"
                        + " nichts: Schreibt ein Zweig von /beruf seine Zeilen wieder"
                        + " selbst, bleibt die 1 dort stehen, und der Spieler liest einen"
                        + " Satz, den seine sprache.yml nicht mehr aendert. Eine zu"
                        + " niedrige Zahl bei name heisst, dass an einer Stelle der"
                        + " technische Schluessel steht - \"du bist jetzt bergmann\".");
    }

    @Test
    @DisplayName("31w - jede Satzmethode von Bundtext wird genau so oft gerufen")
    void jedeSatzmethodeVonBundtextWirdGenauSoOftAufgerufen() {
        assertEquals(new TreeMap<>(AUFRUFE_VON_BUNDTEXT),
                zaehleSatzmethoden("Bundtext.java"),
                "Bundtext sendet nicht, also sagt SENDESTELLEN ueber seine zwei"
                        + " Methoden nichts: Schreibt ein Zweig seine Zeilen wieder"
                        + " selbst, bleibt die Zahl dort stehen, und der Spieler"
                        + " liest einen Satz, den seine sprache.yml nicht mehr"
                        + " aendert.");
    }

    @Test
    @DisplayName("31x - jeder Bundsatz traegt die Art, die sein Weg braucht")
    void jederBundsatzTraegtSeineArt() {
        List<String> gefunden = new ArrayList<>();
        for (BundSatz satz : BundSatz.values()) {
            gefunden.add(satz.name() + " -> " + satz.art().name());
        }
        // Die Aufzaehlung selbst und kein Quelltext, wie in 31u: Die Art ist eine
        // Zusicherung des Vertrags, und so ist auch eine mehrzeilige Deklaration
        // mitgenommen.
        assertEquals(ARTEN_IN_BUNDSATZ, gefunden, "Die zwei Arten von BundSatz"
                + " sind zwei verschiedene Wege, und beide Richtungen sind"
                + " im Spiel sichtbar: Eine Spielerzeile mit Art.WORT laedt wegen"
                + " ihres Farbtags gar nicht erst, und eine Befehlsbeschreibung mit"
                + " Art.SATZ laesst Sprache.wort beim Anmelden der Befehle werfen."
                + " Die Reihenfolge zaehlt mit - ein Tausch zwischen zwei"
                + " Konstanten liesse eine Menge unveraendert.");
    }

    @Test
    @DisplayName("31y - jeder Nahtaufruf von /freimarken nimmt seine Quellen in der"
            + " richtigen Reihenfolge")
    void jederNahtaufrufNimmtSeineQuellenInDerRichtigenReihenfolge() {
        String quelle = Quellen.text(datei("BundBefehle.java"));
        List<String> gefunden = new ArrayList<>();
        var aufruf = BUNDAUFRUF.matcher(quelle);
        while (aufruf.find()) {
            List<String> quellen = new ArrayList<>();
            var marke = BUNDQUELLE.matcher(aufruf.group(2));
            while (marke.find()) {
                quellen.add(marke.group());
            }
            gefunden.add(aufruf.group(1) + ": " + String.join(", ", quellen));
        }
        // Und die zweite Stelle, eine Datei weiter: der Bau des Standwerts.
        var bau = STANDBAU.matcher(Quellen.text(datei("FreimarkenPlugin.java")));
        while (bau.find()) {
            List<String> quellen = new ArrayList<>();
            var marke = STANDQUELLE.matcher(bau.group(2));
            while (marke.find()) {
                quellen.add(marke.group());
            }
            gefunden.add(bau.group(1) + ": " + String.join(", ", quellen));
        }
        // Die Zahl eigens, wie in 31m, 31r und 31s: Findet das Muster seine Form
        // nicht mehr, sagt die Meldung sonst nicht, dass ein MUSTER nachzuziehen
        // ist - eine leere Liste gegen eine leere Liste bliebe gruen.
        assertEquals(4, gefunden.size(), "gesucht werden ZWEI Nahtaufrufe in"
                + " BundBefehle und ZWEI Zusammenbauten in FreimarkenPlugin."
                + " Fehlt einer,"
                + " hat das Muster ihn nicht"
                + " gefunden; dann gehoert das Muster nachgezogen und nicht die"
                + " Probe gestrichen: " + gefunden);
        assertEquals(QUELLEN_DER_BUNDNAHT, gefunden, "Drei String, zwei"
                        + " boolean und zwei long stehen hier nebeneinander, und"
                        + " jeder Tausch innerhalb einer Gruppe uebersetzt"
                        + " fehlerfrei. Die Naht selbst prueft SendewegTest mit"
                        + " eigenen Probewerten und sieht den Aufrufort nicht.");
    }

    @Test
    @DisplayName("31z - die zwei Antworten von /freimarken gehen an den, der gefragt hat")
    void dieAntwortenVonFreimarkenGehenAnDenFragenden() {
        String quelle = Quellen.text(datei("BundBefehle.java"));
        List<String> gefunden = new ArrayList<>();
        var paar = SENDEPAAR.matcher(quelle);
        while (paar.find()) {
            gefunden.add(paar.group(1) + " -> " + paar.group(2));
        }
        // Die LISTE in Quellreihenfolge und keine Menge, wie in 31e: Ein
        // verdoppelter Sendeort und zwei getauschte Empfaenger bleiben in einer
        // Menge beide gruen.
        assertEquals(SENDEPAARE_IN_BUNDBEFEHLE, gefunden, "Dieselbe Tafel"
                + " wie fuer /tpa, nur spaeter: Ginge eine der zwei Listen an"
                + " einen anderen Audience, blieben die 35 Sendestellen, die"
                + " Aufrufzahlen und alle Bilder gruen - und der Spieler bekaeme"
                + " auf /freimarken keine Antwort.");
    }

    /**
     * Wie oft jede Methode der Naht einer Datei in ihr selbst gerufen wird.
     *
     * <p>Zwei Proben teilen sich diesen Weg (31i und 31j), damit die zweite nicht eine
     * Abschrift der ersten ist. Gezaehlt werden die {@code ...Zeilen} UND die
     * {@code sende...}: Ohne die zweiten waere ein ganz weggefallener Aufruf gruen, weil
     * das {@code forEach} innerhalb der Sendemethode steht und {@link #SENDESTELLEN}
     * damit unveraendert bleibt.
     */
    private static Map<String, Integer> nahtaufrufe(String name) {
        String quelle = Quellen.text(datei(name));
        Map<String, Integer> gezaehlt = new TreeMap<>();
        var deklaration = NAHTMETHODE.matcher(quelle);
        while (deklaration.find()) {
            String methode = deklaration.group(1);
            // Minus eins: die Deklaration selbst. Die Ruecksicht auf das Zeichen davor
            // haelt zuSchnellZeilen von zuSchnellHintereinander getrennt - genau wie in
            // 31d bodenZeilen von gruppenbodenZeilen.
            gezaehlt.put(methode, treffer(Pattern.compile(
                    "(?<![\\w$.])" + methode + "\\s*\\("), quelle) - 1);
        }
        assertFalse(gezaehlt.isEmpty(), "die Suche hat die Naht von " + name + " nicht"
                + " gefunden - dann waere diese Tafel gruen, ohne etwas gesehen zu haben");
        return gezaehlt;
    }

    /**
     * Die Deklaration einer Methode der Naht - eine Zeilen-Methode oder ein Sendeweg.
     *
     * <p>Weiter als {@link #ZEILENMETHODE}, und zwar um die {@code sende...}: Fuer
     * {@code Reise} und {@code Aufwaermzeit} liegt das {@code forEach} INNERHALB dieser
     * Methoden, also sagt {@link #SENDESTELLEN} nichts darueber, ob sie ueberhaupt noch
     * gerufen werden. Erkannt wird an der Namenskonvention und nicht am Rueckgabetyp -
     * {@code static void} allein traefe auch jede andere stille Methode.
     *
     * <p>Die dritte Form, {@code ...Wort}, kam mit {@code RueckwegBefehle.letzterOrtWort}
     * dazu: Ein Griff, der ein {@code Art.WORT} aus der Datei holt, damit es als WERT in
     * einen fremden Satz geht. Er sendet nichts und baut keine Zeile, ist aber dieselbe
     * Naht - und ohne ihn in dieser Suche saehe keine Tafel, dass er noch gerufen wird.
     * Der Name folgt {@code ParzellenBefehle.preisWort}. Dass {@code Reise} und
     * {@code Aufwaermzeit} heute keinen solchen Griff haben, macht diese Erweiterung fuer
     * sie zu einer blossen VERSCHAERFUNG: Entsteht dort einer, sind 31i oder 31j rot, bis
     * er in der Tafel steht.
     */
    private static final Pattern NAHTMETHODE = Pattern.compile(
            "static [\\w<>]+ (\\w+Zeilen|\\w+Wort|sende[A-Z]\\w*)\\s*\\(");

    /**
     * Eine Wache von {@code Reise.pruefe} mit dem Hindernis, das sie liefert.
     *
     * <p>{@code [^;]} und nicht {@code .}, aus demselben Grund wie bei
     * {@link #SENDEPAAR}: So kann ein Treffer nicht von einer Wache in die Antwort der
     * naechsten laufen - zwischen zwei Wachen steht immer ein Semikolon, naemlich das
     * der Rueckgabe.
     *
     * <p>Gefragt wird nach dem Namen der METHODE, die die Wache aufruft, und nicht nach
     * der ganzen Bedingung: {@code getMaxHeight} steht nur in der Hoehenwache,
     * {@code getWorldBorder} nur in der Grenzwache, und ein umgestellter Vergleich macht
     * diese Probe damit nicht rot. {@code getMaxHeight} und nicht
     * {@code getMinHeight}, weil die Hoehenwache beide nennt und der zweite der naehere
     * ist.
     */
    private static final Pattern HINDERNISWACHE = Pattern.compile(
            "(isWorldLoaded|getVehicle|getMaxHeight|getWorldBorder|taugt)[^;]*?"
                    + "return Optional[.]of\\(Hindernis[.](\\w+)\\)");

    /**
     * Die Wache eines Zweiges von {@code Reise.fuehre} mit dem Sendeweg, den sie ruft.
     *
     * <p>{@code [^;]} wie bei {@link #HINDERNISWACHE} und aus demselben Grund: So kann
     * ein Treffer keine zwei Anweisungen ueberspannen. Der Kommentar, der in der
     * Auswertung des Teleports zwischen der Wache und dem Aufruf steht, stoert dabei
     * nicht - er traegt kein Semikolon.
     */
    private static final Pattern ZWEIGWACHE = Pattern.compile(
            "(getWorld|isEmpty|geklappt)[^;]*?sende(\\w+)\\s*\\(");

    /** Ein Ereignis der {@code Aufwaermzeit} - die zwei, die abbrechen, und das stumme. */
    private static final Pattern ABBRUCHZWEIG = Pattern.compile(
            "void\\s+(bei\\w+)\\s*\\(");

    /**
     * Die Wahl eines Abbruchgrundes - QUALIFIZIERT, also mit Punkt.
     *
     * <p>Damit trifft dieses Muster weder die Aufzaehlung selbst noch den Parameter
     * {@code Abbruchgrund grund}, sondern nur die Stelle, an der ein Zweig sich fuer
     * einen entscheidet.
     */
    private static final Pattern ABBRUCHWAHL = Pattern.compile(
            "Abbruchgrund[.](\\w+)");

    /** Die Weiterreise bei {@code /tpaccept}: Empfaenger, Ort und Name in einem Aufruf. */
    private static final Pattern REISEPAAR = Pattern.compile(
            "reise\\s*[.]\\s*fuehre\\s*\\(\\s*(\\w+)\\s*,\\s*(\\w+)\\s*[.]\\s*"
                    + "getLocation\\s*\\(\\s*\\)\\s*,\\s*(\\w+)\\s*[.]\\s*getName"
                    + "\\s*\\(\\s*\\)\\s*[,)]");

    /**
     * Die Richtung von {@code /tpaccept}: wer wandert und wer bleibt.
     *
     * <p>Zwei Zeilen und nicht eine, weil genau ihr Tausch der Fehler ist. Der Name
     * der Bedingung steht mit im Muster: {@code annehmerWandert} ist die eine Stelle,
     * an der die Richtung entschieden wird, und ein zweiter Ternaer mit einem anderen
     * Namen waere eine zweite Stelle - die soll diese Probe sehen.
     */
    private static final Pattern REISERICHTUNG = Pattern.compile(
            "Player\\s+(wandert|bleibt)\\s*=\\s*annehmerWandert\\s*[?]"
                    + "\\s*(\\w+)\\s*:\\s*(\\w+)\\s*;");

    /** Die Deklaration einer reinen Methode, die Zeilen baut. */
    private static final Pattern ZEILENMETHODE = Pattern.compile(
            "static (?:List<Component>|Component) (\\w+)\\s*\\(");

    /**
     * Die Deklaration einer Satzmethode einer Nahtdatei.
     *
     * <p>Weiter als {@link #ZEILENMETHODE}, weil bei {@code Spielzeittext} die halbe
     * Klasse {@code String} zurueckgibt: Der Takt-Abstand und die vier Zahlformen
     * werden in eine andere Zeile EINGESETZT und sind keine Zeile fuer sich. Und ohne
     * Ruecksicht auf {@code private}, damit {@code zustandZeile} mitgezaehlt wird.
     *
     * <p>Seit Bauschritt 7 zaehlt 31w mit demselben Muster auch {@code Bundtext},
     * obwohl dort keine Methode {@code String} liefert. Das ist Absicht: Das weitere
     * Muster bleibt rot, falls dort je ein Wortstueck entsteht - das engere waere
     * stumm.
     */
    private static final Pattern SATZMETHODE = Pattern.compile(
            "static (?:List<Component>|Component|String) (\\w+)\\s*\\(");

    /**
     * Die Deklaration eines Anzeigezweiges von {@code /freimarken spielzeit}.
     *
     * <p>Der Grossbuchstabe nach {@code zeige} trennt die zwei Zweige von der
     * gemeinsamen Sendemethode {@code zeige(...)}, die keine eigene Ueberschrift waehlt,
     * sondern die fertige entgegennimmt.
     */
    private static final Pattern ANZEIGEZWEIG = Pattern.compile(
            "void\\s+(zeige[A-Z]\\w*)\\s*\\(");

    /** Der Aufruf einer Ueberschrift - qualifiziert, weil er auswaerts steht. */
    private static final Pattern UEBERSCHRIFT = Pattern.compile(
            "Spielzeittext\\s*[.]\\s*(kopf\\w+)\\s*\\(");

    /**
     * Die Wegwache der {@code Schutzwache} mit dem Handbalken, den sie waehlt.
     *
     * <p>{@code [^;]} und nicht {@code .}, wie bei {@link #HINDERNISWACHE}: So kann
     * ein Treffer keine zwei Anweisungen ueberspannen und nicht in die Antwort der
     * naechsten Wache laufen.
     */
    private static final Pattern WEGWACHE = Pattern.compile(
            "(feldBei)[^;]*?Schutztext[.](\\w+)\\s*\\(");

    /**
     * Der Grenzternaer mit BEIDEN Antworten - erst die dann-Seite, dann die sonst-Seite.
     *
     * <p>Beide Seiten in EINEM Muster, und das ist der ganze Zweck: Ein Muster, das nur
     * die erste nimmt, sagt nichts darueber, was auf der anderen steht - und genau
     * dieser Tausch lief in Schritt 5 gruen durch. Der Ternaer traegt bis zu seinem
     * Semikolon keines, also kann {@code [^;]} ihn ganz lesen und nicht weiter.
     */
    private static final Pattern GRENZWACHE = Pattern.compile(
            "(enthaelt)[^;]*?[?][^;]*?Schutztext[.](\\w+)\\s*\\([^;]*?:[^;]*?"
                    + "Schutztext[.](\\w+)\\s*\\(");

    /**
     * Der Handbalken, der einen FREMDEN Namen einsetzt - mit der Quelle des Namens.
     *
     * <p>Gesucht wird der Weg vom Aufruf zum Wert und nicht bloss der Aufruf: Der
     * Name muss aus {@code eigentuemer()} kommen. Ein {@code spieler.getName()} an
     * derselben Stelle laesst dieses Muster leer laufen, und dann ist 31r schon an
     * der Zahl der Treffer rot.
     */
    private static final Pattern EIGENTUEMERWACHE = Pattern.compile(
            "Schutztext[.](\\w+)\\s*\\([^;]*?(eigentuemer)\\s*\\(\\s*\\)");

    /**
     * Ein Anlass der {@code Ankunftswache} mit dem Satz, den er waehlt.
     *
     * <p>{@code [^;]} und nicht {@code .}, wie bei {@link #HINDERNISWACHE}: So kann ein
     * Treffer keine zwei Anweisungen ueberspannen. Das ist hier mehr als Vorsicht - es
     * ist der Grund, warum das Muster genau zwei Treffer findet und nicht drei:
     * {@code RESPAWN_ANCHOR} steht ein zweites Mal in der Wache {@code gesperrt}, dort
     * aber in einem Zweig, dem unmittelbar ein Semikolon folgt.
     *
     * <p>Der Name des Anlasses und nicht der der umgebenden Methode: Eine Suche von der
     * Deklaration bis zur Wahl muesste abschnittsweise arbeiten (wie 31h und 31l), und
     * die zwei reinen Methoden der Naht waeren selbst Abschnitte - sie nennen ihren
     * eigenen Namen und wuerden sich selbst zugeordnet.
     */
    private static final Pattern ANKUNFTSANLASS = Pattern.compile(
            "(RESPAWN_ANCHOR|ADVENTURE)[^;]*?(\\w+Zeilen)\\s*\\(");

    /** Ein Griff in die Drossel, mit dem Spieler, dessen Schluessel er nimmt. */
    private static final Pattern DROSSELWACHE = Pattern.compile(
            "letzteMeldung\\.(get|put|remove)\\(\\s*([\\w.()]+)\\.getUniqueId\\(\\)");

    /**
     * Ein Nahtaufruf von {@code Bundtext} mit allem, was in seinen Klammern steht.
     *
     * <p>{@code [^;]} und nicht {@code .}: So kann ein Treffer keine zweite
     * Anweisung ueberspannen. Das {@code .forEach} am Ende ist der Anker, an dem
     * die sparsame Suche haltmacht - ohne ihn endete sie an der ersten inneren
     * Klammer.
     */
    private static final Pattern BUNDAUFRUF = Pattern.compile(
            "Bundtext\\s*[.]\\s*(\\w+)\\s*\\(([^;]*?)\\)\\s*[.]\\s*forEach");

    /**
     * Die Quellen, die am Aufrufort vorkommen DUERFEN - ein enger Wortvorrat.
     *
     * <p>Nicht jeder Bezeichner, sondern genau die sieben, die die Reihenfolge
     * entscheiden. Ein weiter Vorrat faende auch {@code sprache} und {@code besessen},
     * und {@code besessen} steht INNERHALB der zwei Preisaufrufe - die Liste
     * stuende dann voller Glieder, die nichts zusichern.
     */
    private static final Pattern BUNDQUELLE = Pattern.compile(
            "stand[.]version|stand[.]javaFassung|stand[.]minecraft"
                    + "|stand[.]fluechtig|hasPermission|preisFuerNaechste"
                    + "|gesamtpreisFuer");

    /**
     * Der Bau des Standwerts im Plugin - vier Angaben nebeneinander.
     *
     * <p><b>Der Auszug hat die Gefahr VERSCHOBEN, nicht beseitigt.</b> Vorher
     * standen die drei Fassungen und der Ablagezustand als Argumente am
     * Nahtaufruf; jetzt stehen sie als Komponenten eines {@code record}.
     * Drei {@code String} nebeneinander tauschen so widerstandslos wie vorher,
     * nur eine Datei weiter. Darum liest diese Probe BEIDE Stellen.
     *
     * <p><b>Gierig und nicht sparsam</b>, anders als {@link #BUNDAUFRUF}: Dort
     * macht das {@code .forEach} am Ende die Suche fest, hier gibt es keinen
     * solchen Anker. Sparsam gesucht endete der Treffer an der ersten inneren
     * Klammer - bei {@code getPluginMeta()} -, und die Tafel sah nur die erste
     * der vier Angaben. Gemessen am 06.11.2026. Gierig endet sie an der letzten
     * Klammer vor dem Semikolon, und darum steht der Bau des Standwerts im
     * Plugin als EIGENE Anweisung.
     */
    private static final Pattern STANDBAU = Pattern.compile(
            "new (BundBefehle(?:[.]Stand)?)\\(([^;]*)\\)");

    /**
     * Was in den zwei Zusammenbauten vorkommen DARF - wieder ein enger Vorrat.
     *
     * <p>Die vier Angaben des Standwerts, die vier Griffe der Verwaltungszweige,
     * der Spielzeitzweig und die zwei Grenzen. <b>Die Griffe stehen mit drin,</b>
     * weil der Auszug gerade dort eine neue Gelegenheit geschaffen hat: Vorher
     * stand jeder Zweig an seinem Wort im Baum, jetzt gehen vier gleich geformte
     * Lambdas in einen Konstruktor. Vertauscht sagt {@code /freimarken welt} die
     * Vorgenerierung auf, und jede Zahltafel bleibt gruen.
     */
    private static final Pattern STANDQUELLE = Pattern.compile(
            "getPluginMeta|Runtime[.]version|getMinecraftVersion|fluechtig"
                    + "|spielzeitBefehle[.]spielzeit|zeigeWelt"
                    + "|zeigeVorgenerierung|neulade|bringeZurParzelle"
                    + "|grenze[.]von|grenze[.]bis");

    /** Der Handbalken mit seinem Empfaenger und dem Wortlaut, den er bekommt. */
    private static final Pattern BALKENWACHE = Pattern.compile(
            "(\\w+)\\.sendActionBar\\((\\w+)\\(");

    @Test
    @DisplayName("31v - die Spannen im Stadtfeldgenerator, Zeile fuer Zeile")
    void dieSpannenImStadtfeldgenerator() {
        // Keine Probe kann den Generator laufen lassen - dazu braucht er ein ChunkData
        // vom Server. Also wird der Quelltext gelesen, und zwar die UNTERE und die OBERE
        // Grenze jeder Spanne als TEXT: Genau dort sass der Fehler vom 11.11.2026. Die
        // Wand begann bei Feldboden.BODEN statt bei unten und endete bei BODEN +
        // BARRIERE_HOCH statt bei wandBis() - ein Loch darunter und ein Block zu wenig
        // darueber, und beides sah in einer Zaehlung der Aufrufe voellig richtig aus.
        String quelle = Quellen.text(datei("StadtfelderGenerator.java"));
        List<String> gefunden = new ArrayList<>();
        var spanne = Pattern.compile(
                "setRegion[(]lx, ([^,]+), lz, lx [+] 1, ([^,]+), lz [+] 1,").matcher(quelle);
        while (spanne.find()) {
            gefunden.add(spanne.group(1) + " .. " + spanne.group(2));
        }

        assertEquals(List.of(
                        "unten .. Feldboden.wandBis()",
                        "unten .. unten + 1",
                        "unten + 1 .. Feldboden.ERDE_AB",
                        "Feldboden.ERDE_AB .. Feldboden.BODEN"),
                gefunden,
                "die erste Spanne ist die WAND und muss von der Weltunterkante bis"
                        + " wandBis() reichen; die drei anderen sind Grundgestein, Stein"
                        + " und Erde einer Feldspalte. Steht in der ersten wieder"
                        + " Feldboden.BODEN, ist unter der Wand Luft - und wer am"
                        + " Feldrand einen Block tief graebt und zur Seite tritt, faellt"
                        + " in die Leere.");
    }

    @Test
    @DisplayName("31w - was im Weltenbau wirklich an die Weltgrenze geht")
    void wasImWeltenbauAnDieWeltgrenzeGeht() {
        // Weltenbau braucht einen laufenden Server; keine Probe kann setzeGrenze rufen.
        // Darum steht hier, was den beiden Setzern UEBERGEBEN wird, als Text. Bis zum
        // 11.11.2026 hiess es setSize(wirksam) und setCenter(0.0, 0.0) - fuer die
        // Stadtfelder beides falsch: 6000 um 0/0 schneidet 84 Felder an, und die Mitte
        // der Freistaedtewelt ist -16, nicht 0.
        String quelle = Quellen.text(datei("Weltenbau.java"));
        List<String> gefunden = new ArrayList<>();
        var setzer = Pattern.compile("rand[.](setCenter|setSize)[(]([^;]*)[)];")
                .matcher(quelle);
        while (setzer.find()) {
            gefunden.add(setzer.group(1) + "(" + setzer.group(2) + ")");
        }

        assertEquals(List.of("setCenter(mitte, mitte)", "setSize(kante)"), gefunden,
                "beide Werte muessen aus der abgeleiteten Grenze kommen und nicht aus"
                        + " der Zahl in der Einstellungsdatei. Steht hier wieder"
                        + " setSize(wirksam), laeuft die Weltgrenze der Freistaedte"
                        + " mitten durch Stadtfelder - und ein /warp auf das aeusserste"
                        + " Feld setzt den Spieler VOR die eigene Grenze.");
    }

    @Test
    @DisplayName("31x - das Mindestmass der Weltgrenze steht im Weltenbau genau einmal")
    void dasMindestmassStehtGenauEinmal() {
        // Grenzregel.MINDESTKANTE sind 32 Bloecke. Fuer die Freistaedte gelten 608 - zwei
        // Stadtfelder und eine Leere -, und darunter WIRFT Feldgrenze.ausKante, mitten im
        // Serverstart. Das Mass darf darum nur an der einen Stelle stehen, an der nach
        // der Weltart entschieden wird; alle drei Benutzer (brauchbar, wirksam, klage)
        // bekommen danach dieselbe Variable.
        //
        // Aufgeschrieben wird die ZEILE und nicht ihre Zahl: Eine Zaehlung bliebe gruen,
        // wenn jemand die eine Stelle entfernt und dafuer eine andere einsetzt.
        List<String> zeilen = Quellen.text(datei("Weltenbau.java")).lines()
                .filter(zeile -> zeile.contains("Grenzregel.MINDESTKANTE"))
                .map(String::strip)
                .toList();

        assertEquals(List.of(": Grenzregel.MINDESTKANTE;"), zeilen,
                "steht das Mass wieder unmittelbar in Grenzregel.wirksam oder"
                        + " Grenzregel.brauchbar, prueft der Weltenbau gegen 32 und"
                        + " rechnet gegen 608 - der Server bleibt beim Start stehen.");
    }

    private static Path datei(String name) {
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return datei;
            }
        }
        throw new AssertionError(name + " wurde nicht gefunden - eine Probe, die nichts"
                + " liest, ist gruen, ohne etwas geprueft zu haben");
    }

    private static int treffer(Pattern muster, String text) {
        var lauf = muster.matcher(text);
        int anzahl = 0;
        while (lauf.find()) {
            anzahl++;
        }
        return anzahl;
    }

    private static Set<String> dateienMit(Pattern muster) {
        Set<String> dateien = new TreeSet<>();
        for (Path datei : Quellen.alle()) {
            if (muster.matcher(Quellen.text(datei)).find()) {
                dateien.add(datei.getFileName().toString());
            }
        }
        // Eine leere Menge ist hier immer ein Fehler der Suche und nie ein Befund: Dann
        // waere das Tor darueber gruen, ohne etwas gesehen zu haben.
        assertFalse(dateien.isEmpty(), "die Suche hat keine einzige Datei gefunden");
        return dateien;
    }
    @Test
    @DisplayName("31ab - jede Startpruefung des Plugins wird auch GERUFEN")
    void jedeStartpruefungWirdGerufen() {
        // DER FEHLER, DEN DIESE PROBE FAENGT, ist am 09.11.2026 wirklich passiert: Die
        // Pruefung der Ladeneinheiten war fertig gebaut, mit Javadoc und Klagetexten -
        // und niemand rief sie. Ein Probenlauf meldet so etwas nie: Die Methode ist
        // richtig, sie ist nur tot. Erst im Spiel faellt es auf, und zwar dadurch, dass
        // ein Fehler NICHT gemeldet wird - also gar nicht.
        //
        // FreimarkenPlugin ist ohne laufenden Server nicht zu starten, pruefeTore und
        // pruefeLadeneinheiten haben darum keine Verhaltensprobe. Was der Quelltext
        // hergibt, ist diese eine Zusage - und sie ist die wichtigste von ihnen.
        //
        // Quellen.text liest OHNE Kommentare: Ein Aufruf, der nur in einem Javadoc
        // steht, ruft nichts.
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));

        // Die Namen aus dem Quelltext holen und nicht hier auflisten: Eine Liste von
        // Hand bliebe beim naechsten Zuwachs stehen, und dann ist die neue Pruefung
        // genauso tot wie die alte - nur dass jetzt eine gruene Probe daneben steht.
        //
        // ZWEI FAMILIEN seit dem 19.11.2026: pruefe* UND nenne*. Die zweite kam mit
        // nenneRaenge dazu und waere durch dieses Netz gefallen - dabei ist sie
        // dieselbe Sache: eine Methode, die nur meldet, meldet eben gar nichts, wenn
        // niemand sie ruft. Das Muster faengt beide, und eine dritte Familie muesste
        // hier eingetragen werden - das ist der Preis dafuer, dass es ueberhaupt ein
        // Muster gibt.
        var namen = new java.util.TreeSet<String>();
        var sucher = java.util.regex.Pattern
                .compile("private (?:void|String) ((?:pruefe|nenne)[A-Z][A-Za-z]*)\\(")
                .matcher(plugin);
        while (sucher.find()) {
            namen.add(sucher.group(1));
        }
        assertFalse(namen.isEmpty(),
                "keine einzige pruefe-Methode gefunden - dann prueft diese Probe nichts");

        var tot = new java.util.TreeSet<String>();
        for (String name : namen) {
            // Zweimal: die Deklaration und mindestens ein Aufruf. Eine Methode, die nur
            // einmal im Text steht, ist nur erklaert.
            if (plugin.split(name + "\\(", -1).length - 1 < 2) {
                tot.add(name);
            }
        }
        assertEquals(java.util.Set.of(), tot,
                "diese Pruefmethoden werden nirgends gerufen - sie sind gebaut,"
                        + " begruendet und tot: " + tot);
    }
    @Test
    @DisplayName("31ac - der Startwert wird beim Anlegen WIRKLICH gesetzt")
    void startwertWirdBeimAnlegenGesetzt() {
        // DIE EINSPRITZUNG, DIE KEINE PROBE FING (gemessen am 09.11.2026, Fall S6):
        // bauplan.seed(...) aus Weltenbau entfernt - alle 2.418 Proben blieben gruen.
        // Der Grund ist, dass Weltenbau ohne laufenden Server nicht zu betreten ist:
        // WorldCreator, createWorld, getServer. Es gibt dort keine Verhaltensprobe und
        // kann keine geben.
        //
        // Was dann passiert, ist das Schlimmste aus der Reihe der stillen Fehler: Der
        // Schluessel welten.<name>.startwert steht in der config.yml, der Leser liest
        // ihn, die Weltenliste klagt sogar ueber doppelte Werte - und das Gelaende wird
        // trotzdem gewuerfelt. Der Betreiber glaubt an eine wiederholbare Welt und misst
        // seine Tore und Ladeneinheiten in eine ein, die er nie wieder herstellen kann.
        // Genau diese Lage gab es am 09.11.2026 schon einmal, und sie ist der Grund,
        // warum es den Startwert ueberhaupt gibt.
        //
        // Quellen.text liest OHNE Kommentare: Eine Zusage im Javadoc setzt keinen Seed.
        String bau = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals("Weltenbau.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Weltenbau.java fehlt")));

        assertTrue(bau.contains("bauplan.seed(angabe.startwert())"),
                "ohne diese Zeile ist welten.<name>.startwert eine Zahl, die nie wirkt -"
                        + " und jeder eingemessene Quader haengt wieder an einer Welt,"
                        + " die niemand wiederherstellen kann");
        // Und die zweite Haelfte derselben Sache: Eine BESTEHENDE Welt behaelt ihren
        // Startwert, WorldCreator.seed wird fuer sie stillschweigend uebergangen. Ohne
        // diesen Vergleich glaubte der Betreiber, eine Aenderung in der Datei habe
        // gewirkt - dieselbe Falle wie bei der Umgebung, die daneben schon geprueft wird.
        assertTrue(bau.contains("welt.getSeed()"),
                "die Abweichung zwischen Datei und bestehender Welt MUSS gemeldet"
                        + " werden - sonst wirkt eine Aenderung scheinbar und nicht");
    }
    @Test
    @DisplayName("31ad - ein Weltschluessel wird nie von Hand zusammengesetzt")
    void weltschluesselNieVonHand() {
        // DER FEHLER, DEN DIESE PROBE FAENGT, ist am 09.11.2026 IM SPIEL gefunden
        // worden - keine der 2.421 Proben sah ihn:
        //
        // Die config.yml schreibt NAMEN (laeden.welt: altfurt), die Welt traegt
        // SCHLUESSEL (World.key().asString() = freimarken:altfurt). Drei Stellen
        // verglichen das eine mit dem anderen und bekamen immer "ungleich". Sichtbar war
        // nur eine davon: "/laden mieten" sagte "Die Markthalle steht in Altfurt - dort
        // wird gemietet", mitten in Altfurt. Die anderen zwei schwiegen, und das ist das
        // Schlimmere - der Ladenschutz hielt sich ueberall fuer nicht zustaendig (also
        // durfte in jedem gemieteten Laden jeder bauen), und Ladenware fand die Ladenwelt
        // nie, raeumte also keine Truhe.
        //
        // WARUM KEINE PROBE ES SAH: Jede Probe dieser Klassen gibt den Schluessel schon
        // fertig herein ("freimarken:altfurt"). Sie prueft damit eine andere Eingabe als
        // die Wirklichkeit - die Naht zwischen Datei und Welt liegt davor, in
        // FreimarkenPlugin, und das ist ohne Server nicht zu betreten.
        //
        // MarktBefehle machte es seit jeher richtig, aber von Hand: "freimarken:" + name.
        // Genau diese Handarbeit ist der Fehler - sie wird an der naechsten Stelle
        // vergessen, und dann schweigt es.
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));

        assertFalse(plugin.contains("\"freimarken:\" +"),
                "ein Weltschluessel gehoert nicht von Hand zusammengesetzt - dafuer gibt"
                        + " es weltschluessel(name), und nur so gilt dieselbe Regel auch"
                        + " an der naechsten Stelle");
        assertTrue(plugin.contains("new NamespacedKey(this, name).asString()"),
                "die eine Stelle, an der aus einem Namen ein Schluessel wird, MUSS es"
                        + " geben - sonst steht die Handarbeit nur woanders");
    }
    @Test
    @DisplayName("31ae - jeder Verbraucher eines Weltschluessels bekommt ihn umgewandelt")
    void jederVerbraucherBekommtDenSchluessel() {
        // DIE ANDERE HAELFTE VON 31ad, und sie fehlte: Jene Probe verbietet das
        // Handkleben ("freimarken:" + name). Diese hier verbietet das WEGLASSEN - und
        // das war der Fehler, der am 09.11.2026 im Spiel auffiel.
        //
        // Gemessen mit einer Einspritzung (W2): LadenBefehle bekam wieder ladenwelt
        // statt weltschluessel(ladenwelt) - alle 2.422 Proben blieben gruen, und der
        // ganze Ladenbereich war wieder tot (Mieten abgewiesen, Ladenschutz ueberall
        // nicht zustaendig, keine Truhe gefunden). Ein Waechter, der nur die eine
        // Haelfte haelt, ist kein Waechter.
        //
        // DIE LISTE DER VERBRAUCHER KOMMT AUS DEM QUELLTEXT: Wer ein Feld
        // "private final String weltschluessel" hat, erwartet einen Schluessel. Eine
        // handgeschriebene Liste bliebe beim naechsten Verbraucher stehen, und dann ist
        // genau der ungeschuetzt - derselbe Grund wie bei 31ab.
        //
        // NICHT geprueft wird jedes Vorkommen eines Weltnamens: "welten.get(ladenwelt)"
        // ist richtig, denn jene Karte ist nach NAMEN geschluesselt, und
        // "... in " + ladenwelt + ..." ist eine Meldung. Der Name selbst ist nicht
        // falsch - falsch ist, ihn dort zu uebergeben, wo ein Schluessel erwartet wird.
        // JEDE Gestalt des Namens und nicht nur die eine [geschaerft 18.11.2026]:
        // Gesucht wurde "private final String weltschluessel", und damit war ein Feld,
        // das anders heisst, fuer diese Tafel nicht vorhanden - die Verdienstwache haelt
        // seit Schritt 10 einen inselschluessel. Das Muster trifft jetzt jedes Feld,
        // dessen Name auf "schluessel" endet; ein Waechter, der nur eine Schreibweise
        // kennt, ist dort blind, wo gerade gebaut wird.
        var feldmuster = Pattern.compile(
                "private final String \\w*[Ss]chluessel\\b");
        var verbraucher = new java.util.TreeSet<String>();
        for (java.nio.file.Path datei : Quellen.alle()) {
            if (feldmuster.matcher(Quellen.text(datei)).find()) {
                String name = datei.getFileName().toString();
                verbraucher.add(name.substring(0, name.length() - ".java".length()));
            }
        }
        assertFalse(verbraucher.isEmpty(),
                "keine einzige Klasse mit einem weltschluessel-Feld gefunden - dann"
                        + " prueft diese Probe nichts");

        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));

        var ohneUmwandlung = new java.util.TreeSet<String>();
        for (String klasse : verbraucher) {
            int stelle = plugin.indexOf("new " + klasse + "(");
            if (stelle < 0) {
                // AUCH DIE FABRIKFORM [18.11.2026]: Mehrere Klassen dieses Projekts
                // entstehen ueber ueberBukkit(...), weil ein Stueck Bukkit darin als
                // Naht steckt - die Angelwache etwa baut dort ihren Stapel. Gesucht
                // wurde nur "new Klasse(", und damit galt sie als "wird gar nicht
                // gebaut": eine Luecke dieser Tafel, keine des Programms. Die PRUEFUNG
                // darunter bleibt dieselbe.
                stelle = plugin.indexOf(klasse + ".ueberBukkit(");
            }
            if (stelle < 0) {
                ohneUmwandlung.add(klasse + " (wird gar nicht gebaut)");
                continue;
            }
            // Die Argumentliste: von der oeffnenden Klammer bis zu ihrer schliessenden.
            int tiefe = 0;
            int ende = stelle;
            for (int i = plugin.indexOf('(', stelle); i < plugin.length(); i++) {
                if (plugin.charAt(i) == '(') {
                    tiefe++;
                } else if (plugin.charAt(i) == ')') {
                    tiefe--;
                    if (tiefe == 0) {
                        ende = i;
                        break;
                    }
                }
            }
            if (!plugin.substring(stelle, ende).contains("weltschluessel(")) {
                ohneUmwandlung.add(klasse);
            }
        }
        assertEquals(java.util.Set.of(), ohneUmwandlung,
                "diese Klassen erwarten einen Weltschluessel und bekommen ihn nicht aus"
                        + " weltschluessel(name): Die config.yml schreibt \"altfurt\","
                        + " die Welt traegt \"freimarken:altfurt\", und der Vergleich der"
                        + " beiden ist immer ungleich - eine Absage, die niemand"
                        + " versteht, oder ein Schutz, der schweigend nicht greift: "
                        + ohneUmwandlung);
    }
    @Test
    @DisplayName("31af - jede Einrichtmethode des Plugins wird auch GERUFEN")
    void jedeEinrichtmethodeWirdGerufen() {
        // DIE ZWEITE HAELFTE VON 31ab, und sie fehlte. Jene Probe sichert die
        // pruefe-Methoden; dieselbe Falle steht aber bei den richte-Methoden offen, und
        // dort ist der Schaden groesser: Eine ungerufene Pruefung meldet einen Fehler
        // nicht, eine ungerufene EINRICHTUNG laesst einen ganzen Bereich gar nicht
        // entstehen. Beim Blockbuch waeren Tabelle, Ablage, Leser, Sammler und Wache
        // gebaut, begruendet, geprueft - und kein Zuhoerer angemeldet. Jede Probe bliebe
        // gruen, und im Spiel waere das Buch fuer immer leer.
        //
        // Quellen.text liest OHNE Kommentare: Ein Aufruf, der nur in einem Javadoc
        // steht, ruft nichts.
        String plugin = plugintext();

        // Die Namen aus dem Quelltext holen und nicht hier auflisten - derselbe Grund
        // wie bei 31ab: Eine Liste von Hand bliebe beim naechsten Zuwachs stehen, und
        // dann ist genau der neue Bereich tot.
        var namen = new java.util.TreeSet<String>();
        var sucher = java.util.regex.Pattern
                .compile("private void (richte[A-Z][A-Za-z]*)\\(")
                .matcher(plugin);
        while (sucher.find()) {
            namen.add(sucher.group(1));
        }
        assertFalse(namen.isEmpty(),
                "keine einzige richte-Methode gefunden - dann prueft diese Probe nichts");

        var tot = new java.util.TreeSet<String>();
        for (String name : namen) {
            if (plugin.split(name + "\\(", -1).length - 1 < 2) {
                tot.add(name);
            }
        }
        assertEquals(java.util.Set.of(), tot,
                "diese Einrichtmethoden werden nirgends gerufen - der ganze Bereich"
                        + " dahinter entsteht nie, und keine Probe sieht es: " + tot);
    }

    @Test
    @DisplayName("31ag - jeder Zeitgeber wird gestartet und VOR der Datenbank beendet")
    void jederZeitgeberWirdGestartetUndVorhalbBeendet() {
        // DREI ZUSAGEN IN EINER PROBE, weil sie dieselbe Naht betreffen: Eine Wache mit
        // starte() und beende() ist ein wiederkehrender Zeitgeber, und davon haengt
        // Geschriebenes ab.
        //
        // Die dritte ist die, die kein Probenlauf je zeigen koennte: beende() MUSS vor
        // datenbank.close() stehen. Steht es danach, laeuft alles weiter wie bisher -
        // nur dass beim Abschalten das Gesammelte verloren geht, weil die Ablage auf
        // eine geschlossene Verbindung schreibt. Sichtbar ist das nur an Zeilen, die
        // fehlen, und zwar genau in der letzten Sekunde vor dem Herunterfahren: der
        // Sekunde, nach der jemand fragt.
        //
        // DIE LISTE DER WACHEN KOMMT AUS DEM QUELLTEXT: Wer starte() UND beende() hat,
        // ist ein Zeitgeber. Eine handgeschriebene Liste bliebe beim naechsten stehen.
        String plugin = plugintext();
        var wachen = new java.util.TreeSet<String>();
        for (java.nio.file.Path datei : Quellen.alle()) {
            String text = Quellen.text(datei);
            if (text.contains("void starte()") && text.contains("void beende()")) {
                String name = datei.getFileName().toString();
                wachen.add(name.substring(0, name.length() - ".java".length()));
            }
        }
        assertFalse(wachen.isEmpty(),
                "keine einzige Wache mit starte() und beende() gefunden - dann prueft"
                        + " diese Probe nichts");

        // Der Koerper von onDisable, und nur er: datenbank.close() steht auch in einem
        // Fehlerzweig beim Aufbau, und dort ist die Reihenfolge eine andere Frage.
        int anfang = plugin.indexOf("public void onDisable()");
        assertTrue(anfang >= 0, "onDisable fehlt in FreimarkenPlugin");
        String abschalten = plugin.substring(anfang);
        int schluss = abschalten.indexOf("datenbank.close()");
        assertTrue(schluss >= 0,
                "onDisable schliesst die Datenbank nicht - dann prueft der Teil dieser"
                        + " Probe nichts, der die Reihenfolge sichert");

        var ungestartet = new java.util.TreeSet<String>();
        var unbeendet = new java.util.TreeSet<String>();
        var zuSpaet = new java.util.TreeSet<String>();
        for (String wache : wachen) {
            String feld = Character.toLowerCase(wache.charAt(0)) + wache.substring(1);
            if (!plugin.contains(feld + ".starte()")) {
                ungestartet.add(wache);
            }
            int beendet = abschalten.indexOf(feld + ".beende()");
            if (beendet < 0) {
                unbeendet.add(wache);
            } else if (beendet > schluss) {
                zuSpaet.add(wache);
            }
        }
        assertEquals(java.util.Set.of(), ungestartet,
                "diese Wachen werden nie gestartet - ihr Zeitgeber laeuft nicht, und"
                        + " alles, was sie sammeln, bleibt fuer immer im"
                        + " Arbeitsspeicher: " + ungestartet);
        assertEquals(java.util.Set.of(), unbeendet,
                "diese Wachen werden in onDisable nicht beendet - ihr letzter Stapel"
                        + " ist beim Herunterfahren verloren, und ihr Zeitgeber laeuft"
                        + " nach dem Abschalten weiter: " + unbeendet);
        assertEquals(java.util.Set.of(), zuSpaet,
                "diese Wachen werden NACH datenbank.close() beendet - sie schreiben"
                        + " dann auf eine geschlossene Verbindung, und das Gesammelte"
                        + " ist verloren. Nichts bricht, nichts wird rot; es fehlen nur"
                        + " Zeilen, und zwar die der letzten Sekunde: " + zuSpaet);
    }

    /** Der Quelltext des Plugins, ohne Kommentare - geteilt von 31ab, 31af und 31ag. */
    private static String plugintext() {
        return Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));
    }
    @Test
    @DisplayName("31aq - jede Ortsregel haengt wirklich an der Schutzwache")
    void jedeOrtsregelHaengtAnDerWache() {
        // DER RIEGEL GEGEN EINE TOTE WACHE, und er hat einen belegten Anlass: Die
        // Ladeneinheiten waren in Teil A reine Geometrie - jeder konnte in jedem Stand
        // bauen -, und in der Stadtfelderwelt griff bis zum 11.11.2026 GAR KEINE Wache.
        // Beide Male war die REGEL richtig gebaut und nur nicht angeschlossen. Kein
        // Probenlauf meldet so etwas: Die Regel hat ihre eigenen Proben, sie sind gruen,
        // und im Spiel geschieht nichts.
        //
        // DIE LISTE KOMMT AUS DEM QUELLTEXT, wie bei 31ab und 31ah: Wer
        // "implements Schutzwache.Ortsregel" schreibt, will geschuetzt haben. Eine
        // handgeschriebene Liste bliebe bei der naechsten Regel stehen - und dann ist
        // genau die ungeschuetzt.
        var regeln = new TreeSet<String>();
        for (Path datei : Quellen.alle()) {
            if (Quellen.text(datei).contains("implements Schutzwache.Ortsregel")) {
                String name = datei.getFileName().toString();
                regeln.add(name.substring(0, name.length() - ".java".length()));
            }
        }
        assertFalse(regeln.isEmpty(), "keine einzige Ortsregel gefunden - dann prueft"
                + " diese Probe nichts");

        String plugin = plugintext();
        var nichtAngeschlossen = new TreeSet<String>();
        for (String regel : regeln) {
            // Gesucht wird das ERZEUGEN - "new Stadtwache(" -, nicht der blosse Name:
            // Ein Feld vom Typ der Regel, das nie besetzt wird, waere sonst ein
            // gueltiger Nachweis.
            if (!plugin.contains("new " + regel + "(")) {
                nichtAngeschlossen.add(regel + " (wird nie gebaut)");
            }
        }
        assertEquals(Set.of(), nichtAngeschlossen,
                "diese Ortsregeln gibt es im Quelltext, aber das Plugin baut sie nie -"
                        + " dann sind sie fertige, gepruefte und WIRKUNGSLOSE Klassen,"
                        + " und in ihrer Welt darf jeder alles: " + nichtAngeschlossen);

        // Und die zweite Richtung: Was gebaut wird, muss auch an die Wache gehen. Die
        // Schutzwache nimmt GENAU EINE Ortsregel; mehrere kommen ueber nacheinander(...)
        // herein. Steht eine Regel im Quelltext, wird aber nicht in diesem Aufruf
        // genannt, haengt sie an nichts.
        int anfang = plugin.indexOf("new Schutzwache(");
        assertTrue(anfang >= 0, "FreimarkenPlugin baut keine Schutzwache mehr");
        int tiefe = 0;
        int ende = anfang;
        for (int i = plugin.indexOf('(', anfang); i < plugin.length(); i++) {
            if (plugin.charAt(i) == '(') {
                tiefe++;
            } else if (plugin.charAt(i) == ')') {
                tiefe--;
                if (tiefe == 0) {
                    ende = i;
                    break;
                }
            }
        }
        String aufruf = plugin.substring(anfang, ende);
        var nichtUebergeben = new TreeSet<String>();
        String aufrufKlein = aufruf.toLowerCase(java.util.Locale.ROOT);
        for (String regel : regeln) {
            // Entweder unmittelbar gebaut ("new Stadtwache(") oder als spaet gelesenes
            // Feld ("() -> stadtwache") - beide Formen nennen den Namen der Regel in
            // diesem Aufruf, die zweite nur kleingeschrieben.
            //
            // OHNE Ruecksicht auf Gross- und Kleinschreibung, und die Annahme dahinter
            // gehoert benannt: Ein Feld heisst in diesem Projekt wie seine Klasse, nur
            // klein. Trifft das eines Tages nicht mehr zu, wird diese Probe rot und
            // verlangt eine genauere Suche - das ist die sichere Richtung. Umgekehrt
            // waere sie still blind.
            if (!aufrufKlein.contains(regel.toLowerCase(java.util.Locale.ROOT))) {
                nichtUebergeben.add(regel);
            }
        }
        assertEquals(Set.of(), nichtUebergeben,
                "diese Ortsregeln werden gebaut, aber nicht an die Schutzwache"
                        + " uebergeben - die fuenfzehn Ereignisarten der Wache fragen"
                        + " sie dann nie: " + nichtUebergeben);
    }

    @Test
    @DisplayName("31ar - jeder Zugang der Schutzwache benennt die Tat, die zu ihm passt")
    void jederZugangBenenntSeineTat() {
        // DIE TAFEL ZU TEIL D1 [12.11.2026]. Dass ein Zugang UEBERHAUPT eine Tat nennt,
        // haelt der Compiler: darfHandeln nimmt sie als Wert, und ein Aufruf ohne sie
        // uebersetzt nicht. Was kein Compiler und keine Verhaltensprobe faengt, ist die
        // FALSCHE Tat - denn solange niemand Rechte abstuft, antworten alle drei gleich,
        // und jede Probe dieses Projekts bliebe gruen. Erst in einer Freistadt, in der
        // der Stadtbesitzer Tueren freigibt und das Bauen sperrt, zeigt sich der Tausch:
        // Stellt jemand beimAbbauen auf BENUTZEN, bauen seine Buerger die Stadt ab.
        //
        // DIE LISTE DER ZUGAENGE KOMMT AUS DEM QUELLTEXT und nicht aus dieser Tabelle:
        // Gesucht wird jedes @EventHandler. Ein neuer Zugang ist damit sofort rot - und
        // zwar mit der Frage, welche Tat er meint, statt stumm durchzulaufen. Das ist der
        // Unterschied zu einer Tafel, die nur ihre eigenen Zeilen prueft.
        String wache = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("Schutzwache.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Schutzwache.java fehlt")));

        // Was jeder Zugang nennen MUSS. Ein tatAn oder tatAmWesen steht fuer "die Tat
        // kommt aus dem Block beziehungsweise aus dem Wesen" - diese zwei Methoden sind
        // in TatTest gemessen, und darum genuegt hier ihr Name.
        var erwartet = new java.util.LinkedHashMap<String, Set<String>>();
        erwartet.put("beimVerlassen", Set.of());
        erwartet.put("beimAbbauen", Set.of("BAUEN"));
        erwartet.put("beimSetzen", Set.of("BAUEN"));
        erwartet.put("beimAusgiessen", Set.of("BAUEN"));
        erwartet.put("beimAufschoepfen", Set.of("BAUEN"));
        erwartet.put("beimAnzuenden", Set.of("BAUEN"));
        erwartet.put("beimBildAbnehmen", Set.of("BAUEN"));
        erwartet.put("beimBildAufhaengen", Set.of("BAUEN"));
        erwartet.put("beimWesenAnklicken", Set.of("tatAmWesen"));
        erwartet.put("beimWesenSchaden", Set.of("BAUEN"));
        erwartet.put("beimFahrzeugSchaden", Set.of("BAUEN"));
        erwartet.put("beimWesenSchoepfen", Set.of("BAUEN"));
        erwartet.put("beimLeinen", Set.of("BAUEN"));
        erwartet.put("beimEntleinen", Set.of("BAUEN"));
        // Der Klickzweig nennt beides: die Tat des BLOCKS aus tatAn, und BAUEN fuer die
        // HAND und fuer den Linksklick. Dass es zwei getrennte Fragen sind, prueft
        // SchutzwacheTest nicht - dafuer braeuchte es ein PlayerInteractEvent; die
        // Begruendung dazu steht in 31x.
        erwartet.put("beimKlicken", Set.of("tatAn", "BAUEN"));

        var gefunden = new java.util.LinkedHashMap<String, Set<String>>();
        int stelle = wache.indexOf("@EventHandler");
        while (stelle >= 0) {
            int kopf = wache.indexOf("public void ", stelle);
            assertTrue(kopf > 0, "nach einem @EventHandler muss eine Methode kommen");
            int klammer = wache.indexOf('(', kopf);
            String name = wache.substring(kopf + "public void ".length(), klammer).trim();
            gefunden.put(name, tatenIn(rumpf(wache, klammer)));
            stelle = wache.indexOf("@EventHandler", klammer);
        }

        // Erst die MENGE der Zugaenge, dann ihr Inhalt: Faellt ein Zugang weg oder kommt
        // einer dazu, soll die Klage das sagen und nicht an einer fehlenden Tat haengen.
        assertEquals(erwartet.keySet(), gefunden.keySet(),
                "die Zugaenge der Schutzwache und die Zeilen dieser Tafel muessen"
                        + " dieselben sein - ein Zugang ohne Zeile ist ein Griff, dessen"
                        + " Recht niemand festgelegt hat");
        assertEquals(erwartet, gefunden,
                "jeder Zugang muss GENAU die Tat nennen, die zu ihm passt. Ein Tausch"
                        + " zwischen zwei Taten laesst jede andere Probe unveraendert:"
                        + " Ohne abgestufte Rechte sagen alle drei dasselbe Nein.");
    }

    /** Der Rumpf der Methode, deren Klammer bei {@code klammer} beginnt. */
    private static String rumpf(String text, int klammer) {
        int anfang = text.indexOf('{', klammer);
        int tiefe = 0;
        for (int i = anfang; i < text.length(); i++) {
            if (text.charAt(i) == '{') {
                tiefe++;
            } else if (text.charAt(i) == '}') {
                tiefe--;
                if (tiefe == 0) {
                    return text.substring(anfang, i);
                }
            }
        }
        throw new AssertionError("Methodenrumpf ab Zeichen " + klammer
                + " hat kein Ende - dann ist der Quelltext nicht lesbar");
    }

    /**
     * Welche Taten in diesem Stueck Quelltext benannt werden.
     *
     * <p>Ueber {@code Tat.values()} und nicht mit drei Namen: Eine vierte Tat waere sonst
     * baubar, ohne dass diese Tafel sie je bemerkt.
     */
    private static Set<String> tatenIn(String stueck) {
        var benannt = new java.util.TreeSet<String>();
        for (Tat tat : Tat.values()) {
            if (stueck.contains("Tat." + tat)) {
                benannt.add(tat.name());
            }
        }
        if (stueck.contains("tatAn(")) {
            benannt.add("tatAn");
        }
        if (stueck.contains("tatAmWesen(")) {
            benannt.add("tatAmWesen");
        }
        return benannt;
    }

    @Test
    @DisplayName("31ah - jede Schluessel-Naht bekommt weltschluessel und nichts anderes")
    void jedeSchluesselnahtBekommtWeltschluessel() {
        // DIE DRITTE HAELFTE DES WELTSCHLUESSELS, und sie fehlte. 31ad verbietet das
        // Handkleben, 31ae das Weglassen bei einem FELD - aber das Blockbuch bekommt den
        // Schluessel ueber eine NAHT (Blockbuchliste.Schluesselmacher), und die hat kein
        // Feld. Gemessen mit einer Einspritzung (B11 am 09.11.2026): "this::weltschluessel"
        // gegen "name -> name" getauscht, und alle 2.516 Proben blieben gruen.
        //
        // Der Schaden ist derselbe wie damals im Ladenbereich: Die config.yml schreibt
        // "altfurt", die Welt traegt "freimarken:altfurt", der Vergleich ist immer
        // ungleich - und das Blockbuch bliebe fuer jede eingetragene Welt stumm leer.
        // Nichts bricht, nichts wird rot, und niemand koennte sagen, warum.
        //
        // DIE LISTE DER NAEHTE KOMMT AUS DEM QUELLTEXT: Wer eine Schnittstelle
        // "Schluesselmacher" erklaert, erwartet eine Umwandlung. Eine handgeschriebene
        // Liste bliebe bei der naechsten Naht stehen, und dann ist genau die
        // ungeschuetzt - derselbe Grund wie bei 31ab, 31ae und 31af.
        var naehte = new java.util.TreeSet<String>();
        for (java.nio.file.Path datei : Quellen.alle()) {
            if (Quellen.text(datei).contains("interface Schluesselmacher")) {
                String name = datei.getFileName().toString();
                naehte.add(name.substring(0, name.length() - ".java".length()));
            }
        }
        assertFalse(naehte.isEmpty(),
                "keine einzige Schluesselmacher-Naht gefunden - dann prueft diese Probe"
                        + " nichts");

        String plugin = plugintext();
        var falschVersorgt = new java.util.TreeSet<String>();
        for (String naht : naehte) {
            // Die Aufrufstelle: der Klassenname, gefolgt von einem Punkt. Gesucht wird
            // die ganze Argumentliste, denn der Macher kann an jeder Stelle stehen.
            int stelle = plugin.indexOf(naht + ".");
            if (stelle < 0) {
                falschVersorgt.add(naht + " (wird nirgends gerufen)");
                continue;
            }
            int klammer = plugin.indexOf('(', stelle);
            if (klammer < 0) {
                falschVersorgt.add(naht + " (kein Aufruf gefunden)");
                continue;
            }
            int tiefe = 0;
            int ende = klammer;
            for (int i = klammer; i < plugin.length(); i++) {
                if (plugin.charAt(i) == '(') {
                    tiefe++;
                } else if (plugin.charAt(i) == ')') {
                    tiefe--;
                    if (tiefe == 0) {
                        ende = i;
                        break;
                    }
                }
            }
            if (!plugin.substring(stelle, ende).contains("weltschluessel")) {
                falschVersorgt.add(naht);
            }
        }
        assertEquals(java.util.Set.of(), falschVersorgt,
                "diese Naehte wandeln einen Weltnamen in einen Schluessel um und"
                        + " bekommen die Umwandlung nicht aus weltschluessel(...). Die"
                        + " config.yml schreibt \"altfurt\", die Welt traegt"
                        + " \"freimarken:altfurt\", und der Vergleich der beiden ist"
                        + " immer ungleich - der ganze Bereich dahinter bleibt dann stumm"
                        + " leer: " + falschVersorgt);
    }
    @Test
    @DisplayName("31ai - wer ein Feld fuellt, wird vor dem gerufen, der es braucht")
    void einrichtungInDerRichtigenReihenfolge() {
        // DER FEHLER, GEGEN DEN DIESE PROBE STEHT: richteBlockbuchEin() baut die
        // Blockraeumung, richteSpielzeitEin() gibt sie dem Takt mit. Standen die beiden
        // in der anderen Reihenfolge, bekaeme der Takt ein null - und weil das ein
        // erlaubter Wert ist (ohne Datenbank gibt es nichts zu raeumen), faellt NICHTS
        // auf. Das Blockbuch wuechse fuer immer, die Frist waere stumm wirkungslos, und
        // keine Probe und keine Meldung sagte es.
        //
        // Geprueft wird die STELLE der Aufrufe in onEnable, nicht die Reihenfolge der
        // Methoden im Quelltext: Was zaehlt, ist, wann sie laufen.
        // DIE LISTE DER MITFAHRER WIRD NICHT VON HAND GEFUEHRT, sondern im Aufruf des
        // Taktes GELESEN. Vorher stand hier genau EIN Paar (Blockbuch und Spielzeit), und
        // am 10.11.2026 ist gemessen worden, was das wert ist: Der vierte Mitfahrer
        // truhenlauf kam dazu, und richteTruheEin() hinter richteSpielzeitEin() zu
        // schieben liess alle Proben gruen - dieselbe Fehlerklasse, gegen die diese Probe
        // gebaut wurde, eine Methode weiter. Ein fuenfter Mitfahrer ist jetzt am Tag
        // seiner Einfuehrung geprueft.
        String plugin = plugintext();
        int anfang = plugin.indexOf("public void onEnable()");
        assertTrue(anfang >= 0, "onEnable fehlt in FreimarkenPlugin");
        String start = plugin.substring(anfang);
        int braucht = start.indexOf("richteSpielzeitEin();");
        assertTrue(braucht >= 0,
                "richteSpielzeitEin() wird in onEnable nicht gerufen - dann prueft diese"
                        + " Probe nichts");
        int takt = start.indexOf(TAKTBAU);
        assertTrue(takt >= 0, "new Spielzeitwache( steht nicht in onEnable");

        List<String> geprueft = new ArrayList<>();
        String taktmethode = methodentext("richteSpielzeitEin");
        for (String roh : start.substring(takt + TAKTBAU.length(),
                start.indexOf(");", takt)).split(",")) {
            String feld = roh.trim();
            if (oertlichIn(taktmethode, feld)) {
                // EIN NAME KANN BEIDES SEIN. buch ist ein Feld der Klasse UND eine
                // oertliche Groesse, die drei richte-Methoden je fuer sich fuehren -
                // auch richteSpielzeitEin selbst. Was dort entsteht, verdeckt das Feld
                // und wird in derselben Methode weitergegeben: Es hat keine
                // Reihenfolge. Ohne diese Frage schrieb die Probe den Namen der
                // erstbesten Methode zu, die ihn irgendwo verwendet.
                continue;
            }
            if (!istFeld(plugin, feld)) {
                // NUR FELDER HABEN EINE REIHENFOLGE. buch zum Beispiel ist ein
                // oertlicher Name, den mehrere richte-Methoden fuehren - jede baut ihr
                // eigenes und gibt es in derselben Methode weiter. Ein solcher Name sagt
                // ueber den Startablauf nichts, und ohne diese Frage haette die Probe
                // ihn der erstbesten Methode zugeschrieben, die ihn verwendet.
                continue;
            }
            String fueller = fuellendeMethode(plugin, feld);
            if (fueller == null || fueller.equals("richteSpielzeitEin")) {
                // Ein Feld, das richteSpielzeitEin SELBST fuellt, steht in der richtigen
                // Reihenfolge, weil es dieselbe Methode ist - und ein Wert, den keine
                // richte-Methode setzt, hat keine Reihenfolge.
                continue;
            }
            // ODER DER FUELLER LAEUFT IN richteSpielzeitEin SELBST [Teil E6]:
            // richteShopsEin wird von dort gerufen und nicht aus onEnable, denn das
            // Shopbuch gehoert zum Takt. Dann ist die Frage nicht "vor
            // richteSpielzeitEin", sondern "vor new Spielzeitwache" - und sie bleibt
            // eine Frage: Wer den Aufruf dahinter schiebt, gibt ein null hinein, und
            // weil null erlaubt ist, faellt es nirgends auf.
            int ruftFueller = taktmethode.indexOf(fueller + "();");
            if (ruftFueller >= 0) {
                assertTrue(ruftFueller < taktmethode.indexOf(TAKTBAU),
                        fueller + "() fuellt das Feld " + feld + ", und es wird in"
                                + " richteSpielzeitEin selbst gerufen - aber ERST NACH"
                                + " new Spielzeitwache(). Dann bekommt der Takt ein"
                                + " null, und weil null dort ein ERLAUBTER Wert ist,"
                                + " faellt nichts auf: Der Mitfahrer laeuft nie.");
                geprueft.add(feld);
                continue;
            }
            int baut = start.indexOf(fueller + "(");
            assertTrue(baut >= 0 && baut < braucht,
                    fueller + "() fuellt das Feld " + feld + ", das new Spielzeitwache()"
                            + " mitbekommt - es MUSS vor richteSpielzeitEin() laufen."
                            + " Andersherum bekommt der Takt ein null, und weil null dort"
                            + " ein ERLAUBTER Wert ist, faellt nichts auf: Der Mitfahrer"
                            + " laeuft nie, und keine Meldung sagt es.");
            geprueft.add(feld);
        }
        // [K7] kartenlauf: richteKarteEin baut ihn, und ein null ist im Takt erlaubt (keine
        // Karte) - genau die Lage, gegen die diese Probe steht. Fehlt er im Aufruf von
        // new Spielzeitwache( oder kommt sein Bau hinter richteSpielzeitEin, wird sie rot.
        assertEquals(List.of("blockraeumung", "truhenlauf", "besuchslauf",
                        "verfallslauf", "ladengebuehrlauf", "kartenlauf",
                        "handelsklaerung", "renntakt"), geprueft,
                "GEPRUEFT werden muessen alle Mitfahrer, die aus einer eigenen"
                        + " richte-Methode kommen. Diese Liste steht hier, damit ein Lauf"
                        + " ohne Messung nicht gruen meldet: Fiele die Erkennung aus,"
                        + " waere die Schleife leer und die Probe stumm zufrieden."
                        + " Kommt ein Mitfahrer dazu, gehoert er HIER hinein.");
    }

    /** Der Aufruf, aus dem die Mitfahrer des Taktes gelesen werden. */
    private static final String TAKTBAU = "new Spielzeitwache(";

    /**
     * Ob dieser Methodentext den Namen als eigene, oertliche Groesse fuehrt.
     *
     * <p>Erkannt am Typ davor: Eine oertliche Deklaration faengt mit ihrem Typ an und
     * der ist grossgeschrieben, eine Zuweisung an ein Feld mit dem Namen selbst.
     */
    private static boolean oertlichIn(String text, String feld) {
        for (String zeile : text.lines().toList()) {
            String nackt = zeile.strip();
            if (!nackt.isEmpty() && Character.isUpperCase(nackt.charAt(0))
                    && nackt.contains(" " + feld + " = ")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Ob {@code FreimarkenPlugin} ein FELD dieses Namens hat.
     *
     * <p>Erkannt an der Deklaration ohne Zuweisung auf Klassenebene: Ein oertlicher Name
     * steht immer mit seinem Typ in derselben Zeile wie seine Zuweisung.
     */
    private static boolean istFeld(String plugin, String feld) {
        for (String zeile : plugin.lines().toList()) {
            String nackt = zeile.strip();
            if (nackt.startsWith("private ") && nackt.endsWith(" " + feld + ";")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Die {@code richteXEin}-Methode, die dieses Feld fuellt - oder {@code null}.
     *
     * <p>Gelesen und nicht gepflegt: Eine Liste von Paaren im Quelltext dieser Probe
     * waere eine zweite Abschrift des Startablaufs, und die zweite Abschrift ist immer
     * die, die niemand nachzieht.
     */
    private static String fuellendeMethode(String plugin, String feld) {
        // Mit einem Leerzeichen davor, und das ist kein Schoenheitsfehler: Ohne es
        // endet "mietbuch = " auf "buch = ", und das Feld buch - eine oertliche Groesse
        // von richteSpielzeitEin - waere der Blockbuchmethode zugeschrieben worden.
        String zuweisung = " " + feld + " = ";
        for (int stelle = plugin.indexOf(zuweisung); stelle >= 0;
                stelle = plugin.indexOf(zuweisung, stelle + 1)) {
            int kopf = plugin.lastIndexOf("private void richte", stelle);
            if (kopf < 0) {
                continue;
            }
            // Nur wenn die Zuweisung WIRKLICH in jener Methode steht: Faengt dazwischen
            // schon die naechste an, gehoert sie einer anderen - oder gar keiner.
            if (plugin.substring(kopf + 1, stelle).contains("    private ")) {
                continue;
            }
            return plugin.substring(kopf + "private void ".length(),
                    plugin.indexOf("(", kopf));
        }
        return null;
    }

    @Test
    @DisplayName("31ap - die Stellen der Freien Truhen werden auch GEFUELLT")
    void truhenstellenWerdenGefuellt() {
        // Das Feld traegt die Pruefung, und ein Feld, das niemand fuellt, ist null -
        // dann kehrt pruefeFreieTruhen sofort zurueck und schweigt fuer immer. Genau
        // diese Fehlerklasse hat 31ac und 31ai gefangen; sie hat hier eine dritte
        // Gestalt, weil zwischen Fuellen und Lesen zwei Startschritte liegen.
        //
        // Dass richteTruheEin VOR richteSpielzeitEin laeuft (und damit vor
        // richteShopsEin, das darin steckt), haelt schon 31ai ueber den Mitfahrer
        // truhenlauf.
        assertEquals("richteTruheEin", fuellendeMethode(plugintext(), "truhenstellen"),
                "truhenstellen wird in keiner richte-Methode gesetzt - dann prueft"
                        + " pruefeFreieTruhen nie etwas");
    }

    @Test
    @DisplayName("31ao - die Shopschild-Pruefung fragt anDerKiste und NICHT istShopkiste")
    void truhenpruefungFragtAnDerKiste() {
        // DIE ZEILEN, DIE KEIN LAUF ERREICHT, und eine still umkehrbare Entscheidung:
        // Shopbuch.anDerKiste gibt bei stummer Datenbank eine LEERE Liste ("erfinde
        // keinen Besitzer"), Shopbuch.istShopkiste ein true ("schuetze die Kiste").
        // Beide Antworten sind an ihrer Methode richtig begruendet - hier taugt nur die
        // erste: Mit der zweiten klagte ein Datenbankausfall beim Start ueber JEDE
        // eingetragene Truhenstelle, und eine Klage ueber etwas, das nicht da ist, nimmt
        // der Leser beim naechsten Mal nicht mehr ernst.
        String pruefung = methodentext("pruefeFreieTruhen");

        assertTrue(pruefung.contains("anDerKiste("),
                "ohne diese Frage prueft die Methode gar nichts: " + pruefung);
        assertFalse(pruefung.contains("istShopkiste("),
                "istShopkiste klagt bei stummer Datenbank ueber jede Stelle: "
                        + pruefung);
    }

    @Test
    @DisplayName("31an - die Truhenwache wird angemeldet, sobald eine Stelle eingetragen"
            + " ist")
    void truhenwacheWirdAngemeldet() {
        // DIE ZEILEN, DIE KEIN LAUF ERREICHT: Der Start des Plugins braucht einen
        // laufenden Server. Kehrt sich die Frage nach den Stellen um, wird die Wache NIE
        // angemeldet - und dann ist die Freie Truhe eine gewoehnliche Kiste: kein
        // Tagesdeckel, kein Verbot, kein "einer zur Zeit". Der naechtliche Lauf leert sie
        // weiter, als waere alles in Ordnung, und die Startzeile nennt einen Deckel, den
        // es nicht mehr gibt.
        String start = methodentext("richteTruheEin");

        int lauf = start.indexOf("truhenlauf = new Truhenlauf(");
        int abbruch = start.indexOf("if (!buch.gibtTruhen())");
        int anmelden = start.indexOf("registerEvents(new Truhenwache(");
        assertTrue(lauf >= 0, "der taegliche Lauf wird nicht gebaut: " + start);
        assertTrue(abbruch > lauf,
                "der Lauf entsteht VOR der Abkuerzung: Ohne Stelle gibt es nichts zu"
                        + " leeren, aber die Zeilen von gestern muessen trotzdem geraeumt"
                        + " werden - sonst waeren sie unloeschbar. " + start);
        assertTrue(anmelden > abbruch,
                "die Wache wird angemeldet, und zwar nach der Frage nach den Stellen: "
                        + start);
    }

    /**
     * Der Koerper einer Methode von {@code FreimarkenPlugin} - fuer die Zeilen, die kein
     * Lauf erreicht.
     *
     * <p>Abgeschnitten wird am naechsten Mitglied der Klasse und nicht an einer
     * geschweiften Klammer: Eine Klammer auf vier Leerzeichen steckt auch in jeder auf
     * acht.
     */
    private static String methodentext(String name) {
        String plugin = plugintext();
        int anfang = plugin.indexOf("private void " + name + "(");
        assertTrue(anfang >= 0, name + "() fehlt in FreimarkenPlugin");
        int ende = plugin.indexOf("    private ", anfang + 1);
        return plugin.substring(anfang, ende < 0 ? plugin.length() : ende);
    }
    @Test
    @DisplayName("31aj - jeder Mitfahrer des Spielzeittakts wird auch GERUFEN")
    void jederMitfahrerWirdGerufen() {
        // DIE DRITTE GESTALT DESSELBEN FEHLERS. 31ab sichert die pruefe-Methoden, 31af
        // die richte-Methoden - und hier sitzt sie eine Ebene tiefer: Ein Mitfahrer des
        // Spielzeittakts ist ein FELD, das gehalten, aber nicht gerufen wird.
        //
        // Gemessen mit einer Einspritzung (C5 am 09.11.2026): den Aufruf
        // blockraeumung.imTakt() aus schlag() entfernt, und alle 2.555 Proben blieben
        // gruen. Das Blockbuch wuechse dann fuer immer, die Frist waere stumm
        // wirkungslos, und keine Meldung sagte es - der Zeitgeber laeuft ja, er ruft nur
        // einen weniger.
        //
        // DIE LISTE DER MITFAHRER KOMMT AUS DEM QUELLTEXT: Wer ein Feld der
        // Spielzeitwache ist und eine Methode imTakt() hat, faehrt mit. Eine
        // handgeschriebene Liste bliebe beim naechsten Mitfahrer stehen, und dann ist
        // genau der ungerufen - derselbe Grund wie bei 31ab, 31ae, 31af und 31ah.
        String wache = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("Spielzeitwache.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Spielzeitwache.java fehlt")));

        // Die Felder, deren Typ ein imTakt() hat - das macht sie zu Mitfahrern.
        var mitfahrer = new java.util.TreeMap<String, String>();
        var sucher = java.util.regex.Pattern
                .compile("private final ([A-Z][A-Za-z]*) ([a-z][A-Za-z]*);")
                .matcher(wache);
        while (sucher.find()) {
            String typ = sucher.group(1);
            String feld = sucher.group(2);
            for (java.nio.file.Path datei : Quellen.alle()) {
                if (!datei.getFileName().toString().equals(typ + ".java")) {
                    continue;
                }
                // JEDER Rueckgabetyp und nicht nur void - und das ist gemessen: Hier
                // stand zuerst "void imTakt(", und damit fand die Probe die
                // Blockraeumung NICHT, denn jene gibt ein Ergebnis zurueck. Sie blieb
                // gruen, weil zwei andere Mitfahrer void sind: Sie prueefte also zwei
                // und schwieg ueber den dritten, und die Einspritzung C5 kam durch.
                // Ein Waechter, der nur einen Teil sieht, ist schlimmer als keiner -
                // er bescheinigt, was er nie angesehen hat.
                if (java.util.regex.Pattern
                        .compile("[A-Za-z][A-Za-z.<>]* imTakt\\(")
                        .matcher(Quellen.text(datei)).find()) {
                    mitfahrer.put(feld, typ);
                }
            }
        }
        assertFalse(mitfahrer.isEmpty(),
                "kein einziger Mitfahrer mit imTakt() gefunden - dann prueft diese Probe"
                        + " nichts");

        // Der Koerper von schlag(), und nur er: Ein Aufruf in starte() oder beende()
        // waere kein Mitfahren.
        int anfang = wache.indexOf("private void schlag()");
        assertTrue(anfang >= 0, "schlag() fehlt in Spielzeitwache");
        String takt = wache.substring(anfang);
        int schluss = takt.indexOf("catch (Throwable");
        assertTrue(schluss >= 0,
                "der Takt faengt kein Throwable mehr - dann ist nicht nur diese Probe"
                        + " kaputt, sondern eine Ausnahme beendet den Zeitgeber");
        String koerper = takt.substring(0, schluss);

        var stumm = new java.util.TreeSet<String>();
        for (var eintrag : mitfahrer.entrySet()) {
            if (!koerper.contains(eintrag.getKey() + ".imTakt(")) {
                stumm.add(eintrag.getValue());
            }
        }
        assertEquals(java.util.Set.of(), stumm,
                "diese Mitfahrer haelt die Spielzeitwache, ruft sie aber nicht in"
                        + " schlag() - sie sind gebaut, verdrahtet und tot. Der"
                        + " Zeitgeber laeuft weiter, es faellt also nichts auf; was"
                        + " ausbleibt, ist nur ihre Arbeit: " + stumm);
    }

    /**
     * Die Vorsilben dynamischer Rechte - sie lassen sich nicht anmelden.
     *
     * <p>Ein Rang vergibt {@code freimarken.parzellen.5}, und die Zahl dahinter kennt nur
     * der Betreiber. Solche Knoten sind keine angemeldeten Rechte, sondern WERTE: Das
     * Programm liest sie aus den Rechten des Spielers heraus
     * ({@code Rangzahl.hoechsteAus}), statt zu fragen, ob er eines hat. Sie
     * gehoeren darum nicht in {@code plugin.yml} - und was man nicht anmelden kann, darf
     * eine Probe nicht verlangen.
     *
     * <p><b>Seit dem 25.11.2026 sind nicht mehr alle davon WERTE</b>:
     * {@code freimarken.welt.} und {@code freimarken.stufe.} werden GEFRAGT
     * ({@code Zutrittsregel}). Anmelden lassen sie sich trotzdem nicht - der Teil
     * dahinter ist ein frei gewaehlter Schluessel der {@code config.yml}
     * ({@code welten.<name>}, {@code raenge.leiter.<name>}), und eine
     * {@code plugin.yml} kann nicht aufzaehlen, was der Betreiber morgen eintraegt.
     * Die Folge ist gemessen und milder, als sie klingt: {@code DEFAULT_PERMISSION}
     * ist {@code OP}, ein unangemeldetes Recht gilt also fuer Operatoren als
     * gesetzt. Wer es zugeteilt bekommt, kommt durch; jeder OPERATOR kommt durch,
     * auch ohne Zuteilung - und darum sieht ein Spieltest mit Operatorrechten von
     * diesen zwei Riegeln nichts.
     */
    private static final List<String> RECHTE_VORSILBEN = List.of(
            "freimarken.gruppe.", "freimarken.parzellen.",
            "freimarken.extra.gruppe.", "freimarken.extra.parzellen.",
            "freimarken.inseln.", "freimarken.extra.inseln.",
            // Schritt 11: die Obergrenze der Wolkeninseln. Die Vorsilbe heisst nach
            // der SACHE (wolken) und nicht nach dem Befehl (wolke) - wie inseln
            // neben /werder. Sie darf NICHT in die plugin.yml: Die Zahl dahinter ist
            // frei waehlbar, und ein Eintrag machte die Gegenrichtung dieser Tafel
            // rot (meldet an, keiner fragt).
            "freimarken.wolken.", "freimarken.extra.wolken.",
            // Teil H: die Freistaedte. Dieselbe Bauart, derselbe Grund - und hier war
            // die Vorsilbe bis zum 20.11.2026 die EINZIGE, die niemand las: Der Riegel
            // nahm allein die Zahl aus der config.yml.
            "freimarken.freistaedte.", "freimarken.extra.freistaedte.",
            // 07.12.2026: das Maximum KAUFBARER Heimatpunkte und Warps (HeimatBefehle).
            "freimarken.heimatpunkte.", "freimarken.extra.heimatpunkte.",
            "freimarken.warps.", "freimarken.extra.warps.",
            // 25.11.2026: Die zwei GEFRAGTEN Vorsilben - siehe den Klassenkopf
            // oben. freimarken.stufe. und NICHT freimarken.rang.: Jenes ist schon
            // das angemeldete Recht von /rang, und 31cy liesse mit dieser Vorsilbe
            // jedes Stufenrecht ungeprueft durch (sie beginnt dann mit einem
            // angemeldeten Recht plus Punkt).
            "freimarken.welt.", "freimarken.stufe.",
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            // 07.12.2026, Vertrag aus Teil 7/8: GEFRAGT von der Mitgliedsfrage - je Stufe
            // ein Werteknoten, den der Manager setzt. Gelesen ueber die WIRKSAMEN Rechte,
            // nie ueber hasPermission (dort waere jeder Operator Mitglied).
            "freimarken.mitgliedsstufe.");

    @Test
    @DisplayName("31am - jeder Sprungschluessel steht in der ausgelieferten config.yml")
    void jederSprungschluesselStehtInDerDatei() {
        // FUND VOM 10.11.2026, beim Vorbereiten einer Spielprobe: Der Markt-Tagesdeckel
        // sollte gesenkt werden, und der Kommentar an jener Zeile nennt dafuer
        // wirtschaft.sprung-bestaetigt.markt-tagesdeckel - den es im Abschnitt
        // sprung-bestaetigt nicht gab. Dasselbe fuer laden-lizenz, bonus-grundbetrag und
        // bonus-je-serientag: vier von neun.
        //
        // Kaputt war dadurch nichts, und das ist der Grund, warum es niemandem auffiel:
        // Die Klage nennt den Schluessel samt fertiger Zeile, und wer sie liest, traegt
        // ihn von Hand ein. Im Probeserver steht laden-lizenz genau so da. Aber die
        // ausgelieferte Datei IST die Dokumentation dieses Projekts - ein Abschnitt, der
        // die Haelfte verschweigt, laesst einen Betreiber glauben, es gebe fuer seinen
        // Wert keine Bestaetigung.
        //
        // Gelesen wird die GESTALT des Aufrufs und nicht eine Liste von Hand: Jeder
        // Geldwert mit Sprungschutz geht durch betrag() oder pflichtbetrag(), und der
        // erste Text darin ist sein Schluessel.
        var muster = Pattern.compile("betrag\\(wurzel,[^\"]*\"([a-z-]+)\"");
        var imProgramm = new java.util.TreeSet<String>();
        for (Path datei : Quellen.alle()) {
            var suche = muster.matcher(Quellen.text(datei));
            while (suche.find()) {
                imProgramm.add(suche.group(1));
            }
        }
        // Die Stufenpreise der Freistaedte [07.12.2026]: je Stufe ein GERECHNETER Name
        // (Freistadtliste.stufenpreis), einer je Stufe der Vorgabe ab der zweiten.
        for (int stufe = 2; stufe <= de.freimarken.kern.Ausbauwerte.VORGABE.stufen().size();
                stufe++) {
            imProgramm.add(Freistadtliste.SPRUNG_AUSBAU + stufe);
        }
        // Die Spezialwerkzeuge [J5a]: je Art der Vorgabe zwei gerechnete Namen.
        for (de.freimarken.kern.Werkzeugart art : de.freimarken.kern.Werkzeugwerte.VORGABE
                .arten().keySet()) {
            imProgramm.add(Werkzeugliste.sprungPreis(art));
            imProgramm.add(Werkzeugliste.sprungReparatur(art));
        }
        // Die Berufsstufen [J1]: je Stufe der Vorgabe ein gerechneter Name.
        for (int stufe = 1; stufe <= de.freimarken.kern.Berufsstufenwerte.VORGABE.hoechste();
                stufe++) {
            imProgramm.add(Berufsstufenliste.SPRUNG + stufe);
        }
        // Das Stadtfest [E28]: je Paket der Vorgabe ein gerechneter Name.
        for (String paket : de.freimarken.kern.Festwerte.VORGABE.pakete().keySet()) {
            imProgramm.add(Festliste.SPRUNG + paket);
        }
        assertTrue(imProgramm.size() >= 5,
                "nur " + imProgramm.size() + " Sprungschluessel im Programm gefunden -"
                        + " dann prueft diese Probe fast nichts: " + imProgramm);

        var inDerDatei = new java.util.TreeSet<String>();
        boolean imAbschnitt = false;
        for (String zeile : ausgelieferte("config.yml").split("\n", -1)) {
            if (zeile.startsWith("  sprung-bestaetigt:")) {
                imAbschnitt = true;
                continue;
            }
            if (imAbschnitt) {
                if (zeile.startsWith("    #")) {
                    continue;
                }
                if (!zeile.startsWith("    ")) {
                    imAbschnitt = false;
                    continue;
                }
                inDerDatei.add(zeile.strip().split(":", 2)[0]);
            }
        }

        assertEquals(imProgramm, inDerDatei,
                "jeder Geldwert mit Sprungschutz braucht seine Zeile im Abschnitt"
                        + " wirtschaft.sprung-bestaetigt - und jede Zeile dort braucht"
                        + " ihren Geldwert. Zu wenig heisst: Ein Betreiber findet die"
                        + " Bestaetigung nicht, die seine Klage von ihm verlangt. Zu"
                        + " viel heisst: Er traegt eine ein, die nie etwas deckt.");
    }

    @Test
    @DisplayName("31al - jedes Recht aus dem Programm steht in der plugin.yml")
    void jedesRechtIstAngemeldet() {
        // FUND VOM 10.11.2026, und er lag ein halbes Dutzend Spieltests lang offen:
        // freimarken.beruf und freimarken.markt waren nicht angemeldet.
        //
        // Bukkits PermissibleBase antwortet auf ein Recht, das kein Plugin angemeldet
        // hat, mit Permission.DEFAULT_PERMISSION - und die ist OP. Ein gewoehnlicher
        // Spieler bekommt also false; der Zweig bleibt ihm verborgen (requires) UND
        // verwehrt. Im Programm stand dabei woertlich "jeder".
        //
        // Dass es niemand merkte, hat einen Grund, der sich wiederholen wird: Jeder
        // Spieltest lief mit einem Operator. Ein Recht mit default true verhaelt sich
        // fuer ihn genauso wie ein fehlendes - der Unterschied zeigt sich nur bei einem
        // Spieler ohne Rechte, und der war nie dabei.
        //
        // Gelesen werden die STRING-LITERALE des Programms und die angemeldeten Namen
        // der ausgelieferten plugin.yml. Beides ist die Wahrheit und keine Abschrift:
        // Eine Tafel von Hand gefuehrter Rechte waere genau die zweite Liste, die
        // irgendwann abweicht.
        var imProgramm = new java.util.TreeSet<String>();
        var muster = Pattern.compile("\"(freimarken\\.[a-z.]+)\"");
        for (Path datei : Quellen.alle()) {
            var suche = muster.matcher(Quellen.text(datei));
            while (suche.find()) {
                String recht = suche.group(1);
                if (RECHTE_VORSILBEN.stream().noneMatch(recht::equals)) {
                    imProgramm.add(recht);
                }
            }
        }
        assertTrue(imProgramm.size() > 10,
                "nur " + imProgramm.size() + " Rechte im Programm gefunden - dann"
                        + " prueft diese Probe fast nichts: " + imProgramm);

        var angemeldet = new java.util.TreeSet<String>();
        for (String zeile : ausgelieferte("plugin.yml").split("\n", -1)) {
            if (zeile.startsWith("  freimarken.") && zeile.endsWith(":")) {
                angemeldet.add(zeile.strip().substring(0, zeile.strip().length() - 1));
            }
        }
        assertTrue(angemeldet.size() > 10,
                "nur " + angemeldet.size() + " Rechte in der plugin.yml gelesen: "
                        + angemeldet);

        var fehlen = new java.util.TreeSet<>(imProgramm);
        fehlen.removeAll(angemeldet);
        // Die VORSILBEN fallen hier heraus und nicht oben: Oben wuerde ein Tippfehler
        // in einer Vorsilbe unbemerkt zu einem fehlenden Recht, hier bleibt er sichtbar.
        fehlen.removeIf(recht -> RECHTE_VORSILBEN.stream().anyMatch(recht::startsWith));
        assertEquals(java.util.Set.of(), fehlen,
                "diese Rechte fragt das Programm, und die plugin.yml meldet sie nicht an"
                        + " - Bukkit gibt sie damit NUR Operatoren, und der Zweig"
                        + " dahinter ist fuer jeden anderen verborgen und verwehrt: "
                        + fehlen);

        var ohneGrund = new java.util.TreeSet<>(angemeldet);
        ohneGrund.removeAll(imProgramm);
        assertEquals(java.util.Set.of(), ohneGrund,
                "diese Rechte meldet die plugin.yml an, und kein Zweig fragt sie - ein"
                        + " Betreiber vergibt sie und nichts geschieht: " + ohneGrund);
    }

    /** Eine ausgelieferte Datei aus dem Jar - fuer die Proben, die sie selbst lesen. */
    private static String ausgelieferte(String name) {
        try (var strom = GrenzeTest.class.getClassLoader()
                .getResourceAsStream(name)) {
            assertNotNull(strom, name + " muss im Jar liegen");
            return new String(strom.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException nichtLesbar) {
            throw new IllegalStateException(name + " nicht lesbar", nichtLesbar);
        }
    }

    @Test
    @DisplayName("31ak - kein Dokumentationsblock haengt an einem anderen")
    void keinDokublockOhneDeklaration() {
        // FUND VOM 10.11.2026, und die Lehre steckt nicht im Fehler, sondern darin, wie
        // lange er unsichtbar blieb.
        //
        // In Shopliste.java stand eine neue Methode samt eigenem Javadoc ZWISCHEN dem
        // Doku-Block von bundwort und bundwort selbst. Damit dokumentierte jener Block
        // nichts mehr, und bundwort hatte keine Dokumentation - zwei Verluste aus einer
        // Einfuegung, und der Quelltext sieht an der Stelle vollkommen gewoehnlich aus.
        //
        // Javac MELDET das: -Xlint:all kennt dangling-doc-comments, und die Warnung stand
        // im Bauprotokoll. Gesehen wurde sie trotzdem erst einen Tag spaeter, denn eine
        // Warnung erscheint nur, wenn die Aufgabe wirklich laeuft - und :paper:compileJava
        // war beim naechsten Lauf UP-TO-DATE. Eine Warnung, die nur im ersten Lauf
        // sichtbar ist, ist keine Zusicherung; dieses Projekt uebersetzt ausserdem ohne
        // -Werror, also haette sie den Bau nie angehalten.
        //
        // Diese Probe liest die GESTALT: Ein Block, der mit einer Zeile endet, auf die
        // ein neuer Block folgt, kann unmoeglich an einer Deklaration haengen. Sie liest
        // ALLE drei Module - der naechste Fall entsteht dort, wo gerade gebaut wird.
        List<Path> dateien = Quellen.alleDateien();
        assertTrue(dateien.size() > 100,
                "nur " + dateien.size() + " Quelldateien gefunden - dann prueft diese"
                        + " Probe fast nichts");

        List<String> abgerissen = new ArrayList<>();
        for (Path datei : dateien) {
            String[] zeilen = Quellen.mitKommentaren(datei).split("\n", -1);
            for (int i = 0; i < zeilen.length; i++) {
                // ZWEI Gestalten eines Blockendes, und die zweite war eine Luecke
                // [12.11.2026]: Ein EINZEILIGES Javadoc (/** ... */ in einer Zeile)
                // endet nicht mit einem "*/" auf eigener Zeile. Genau so eines ist in
                // Freistadttext abgerissen, und diese Tafel sah es nicht - gefunden hat
                // es der Uebersetzer im erzwungenen Lauf.
                String hier = zeilen[i].strip();
                boolean blockEndet = hier.equals("*/")
                        || (hier.startsWith("/**") && hier.endsWith("*/"));
                if (!blockEndet) {
                    continue;
                }
                // Die naechste Zeile, die eine DEKLARATION sein koennte. Leerzeilen
                // zaehlen nicht, und ZEILENKOMMENTARE auch nicht - das war die zweite
                // Luecke: Zwischen den zwei Bloecken in Freistadttext stand eine
                // Abschnittsueberschrift mit zwei Schraegstrichen, und die Suche hielt
                // sie fuer den Anfang von Code.
                for (int j = i + 1; j < zeilen.length; j++) {
                    String naechste = zeilen[j].strip();
                    if (naechste.isEmpty() || naechste.startsWith("//")) {
                        continue;
                    }
                    if (naechste.startsWith("/**")) {
                        abgerissen.add(datei.getFileName() + ":" + (i + 1));
                    }
                    break;
                }
            }
        }
        assertEquals(List.of(), abgerissen,
                "an diesen Stellen endet ein Dokumentationsblock, und es folgt ein"
                        + " ZWEITER - der erste haengt damit an keiner Deklaration und"
                        + " dokumentiert nichts, und was er beschrieb, steht ohne"
                        + " Dokumentation da. Javac meldet es als"
                        + " dangling-doc-comments, aber nur im Lauf, in dem wirklich"
                        + " uebersetzt wird: " + abgerissen);
    }

    @Test
    @DisplayName("31at - der Auflagenriegel sitzt VOR der Reise, in reiseInStadt")
    void auflagenriegelVorDerReise() {
        // EINE QUELLTEXTTAFEL UND KEINE VERHALTENSPROBE, und der Grund ist gemessen:
        // Der Erfolgsfall eines Stadtwarps laeuft ohne Server nicht durch - Reise.pruefe
        // fragt ueber Ankunftspunkt.taugt den Boden, und Material.isSolid geht in die
        // Bukkit-Registry, die ohne Server wirft.
        //
        // Was diese Tafel festhaelt, ist die VERDRAHTUNG: Die Auflage wird gefragt, und
        // zwar VOR reise.fuehre. Beides einzeln ist wertlos - eine Regel, die gebaut und
        // gruen geprueft ist und nicht gerufen wird, ist im Spiel unsichtbar
        // wirkungslos; und eine, die NACH der Reise fragt, kommt zu spaet.
        String quelle = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("WarpBefehle.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("WarpBefehle.java fehlt")));
        int riegel = quelle.indexOf("freistadtbuch.darfReisen(");
        int reise = quelle.indexOf("reise.fuehre(spieler, new org.bukkit.Location(");

        assertTrue(riegel > 0, "reiseInStadt fragt die Auflage GAR NICHT - die Regel"
                + " ist dann gebaut, gruen geprueft und im Spiel wirkungslos");
        assertTrue(reise > 0, "die Reise selbst steht nicht mehr da - dann prueft diese"
                + " Tafel die falsche Datei");
        assertTrue(riegel < reise,
                "und der Riegel steht VOR der Reise. Danach waere der Spieler schon in"
                        + " der Stadt, und die Absage kaeme ihm hinterher.");

        // Und die andere Richtung: Zwischen dem Riegel und der Reise steht ein
        // Ausgang. Ohne ihn liest der Abgewiesene seine Absage UND reist trotzdem.
        String dazwischen = quelle.substring(riegel, reise);
        assertTrue(dazwischen.contains("return;"),
                "zwischen Riegel und Reise fehlt das return - dann sendet der Zweig die"
                        + " Absage und reist danach doch: " + dazwischen);
    }


    @Test
    @DisplayName("31au - das Shopbuch bekommt das ECHTE Freistadtbuch, nicht null")
    void shopbuchBekommtDasFreistadtbuch() {
        // DIE EINE ZEILE, DIE KEINE PROBE SIEHT. Jede Shopprobe baut ihr Shopbuch
        // selbst und gibt hinein, was sie messen will; dass der laufende Server dort
        // das echte Buch uebergibt, steht nur in FreimarkenPlugin. Ein null an dieser
        // Stelle liesse den ganzen Riegel lautlos durch - gebaut, gruen geprueft und
        // im Spiel ohne Wirkung. Dasselbe Anliegen wie bei 31at, nur fuer den zweiten
        // Riegel derselben Auflage.
        String quelle = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));
        int bau = quelle.indexOf("new Shopbuch(");
        assertTrue(bau > 0, "der Server baut gar kein Shopbuch mehr - dann prueft diese"
                + " Tafel die falsche Datei");
        int ende = quelle.indexOf("getLogger());", bau);
        assertTrue(ende > bau, "der Bau des Shopbuchs endet nicht mehr am Protokoll -"
                + " diese Tafel liest dann einen Abschnitt, der ihr nicht gehoert");

        String werte = quelle.substring(bau, ende);
        assertTrue(werte.contains("freistadtbuch,"),
                "das Shopbuch bekommt das Freistadtbuch NICHT - der Riegel aus E3b ist"
                        + " dann gebaut, gruen geprueft und im Spiel wirkungslos: "
                        + werte);

        // Und die andere Richtung, denn ein null uebersetzt sich genauso gut: Es darf
        // nicht an die Stelle des Buches geraten.
        // GESUCHT WIRD EIN null-ARGUMENT und nicht das Wort null, und diese Schaerfung
        // ist gemessen: Seit dem 27.11.2026 gibt der Bau zwei Lambdas herein, und eine
        // davon vergleicht selbst gegen null (wer != null). Mit der blanken Wortsuche
        // war die Tafel rot, ohne dass ein Argument fehlte - und ein Fehltreffer in
        // einer Tafel ist eine Einladung, sie auszunehmen. Ein Argument steht als
        // ", null" oder "(null" da; ein Vergleich hat immer einen Operator davor.
        var nullargumente = new java.util.ArrayList<String>();
        for (String form : java.util.List.of(", null,", ", null)", "(null,")) {
            if (werte.contains(form)) {
                nullargumente.add(form);
            }
        }
        assertEquals(java.util.List.of(), nullargumente,
                "an dieser Stelle steht ein null als ARGUMENT - und null heisst hier"
                        + " 'es gibt keine Freistaedte', also laesst der Riegel jeden"
                        + " Shop durch: " + werte);

        // Die REIHENFOLGE im Start: Das Feld muss gefuellt sein, wenn das Shopbuch
        // entsteht. Beide Zweige stehen in onEnable, und ihre Reihenfolge ist die
        // ganze Zusage - richteShopsEin zuerst gaebe ein stilles null hinein.
        int staedte = quelle.indexOf("richteFreistaedteEin();");
        int spielzeit = quelle.indexOf("richteSpielzeitEin();");
        assertTrue(staedte > 0 && spielzeit > 0,
                "einer der beiden Einrichtungszweige heisst nicht mehr so");
        assertTrue(staedte < spielzeit,
                "richteFreistaedteEin laeuft NACH dem Zweig, aus dem richteShopsEin"
                        + " gerufen wird - dann ist freistadtbuch beim Bau des"
                        + " Shopbuchs noch null, und der Riegel wirkt in diesem Lauf"
                        + " nie");
    }

    @Test
    @DisplayName("31av - die Spannen im Inselgenerator, Zeile fuer Zeile")
    void dieSpannenImInselgenerator() {
        // Dieselbe Tafel wie 31v fuer die Stadtfelder, und aus demselben Grund: Keine
        // Probe kann den Generator laufen lassen - dazu braucht er ein ChunkData vom
        // Server. Also wird der Quelltext gelesen, und zwar die UNTERE und die OBERE
        // Grenze jeder Spanne als TEXT.
        //
        // Hier haengt mehr daran als dort, denn alle vier Spannen rechnen mit demselben
        // GIPFEL: Verrutscht eine, hat die Spalte ein Loch oder einen Block zu viel - und
        // zwar nur in der Tiefe, in der dieser Gipfel liegt. Auf dem Inselinneren waere
        // das nie zu sehen, am Hang unter Wasser schon gar nicht.
        String quelle = Quellen.text(datei("InselnGenerator.java"));
        List<String> gefunden = new ArrayList<>();
        var spanne = Pattern.compile(
                "setRegion[(]lx, ([^,]+), lz, lx [+] 1, ([^,]+), lz [+] 1,").matcher(quelle);
        while (spanne.find()) {
            gefunden.add(spanne.group(1) + " .. " + spanne.group(2));
        }

        assertEquals(List.of(
                        "unten .. unten + 1",
                        "unten + 1 .. gipfel - Inselboden.ERDE_TIEF",
                        "gipfel - Inselboden.ERDE_TIEF .. gipfel",
                        "gipfel + 1 .. Inselboden.MEERESSPIEGEL + 1"),
                gefunden,
                "Grundgestein, Stein, Erde und das Wasser darueber - alle vier vom Gipfel"
                        + " dieser Spalte aus gerechnet. Steht in einer wieder eine feste"
                        + " Hoehe, liegt die Erde am Meeresgrund mitten im Stein und der"
                        + " Grund selbst ist nackter Fels");

        // Und der Riegel vor der Wasserspanne: Auf dem Inselinneren liegt der Gipfel
        // UEBER der Wasserlinie, und eine Spanne von 64 bis 63 waere eine, die oben unter
        // unten liegt. Was setRegion damit tut, ist nirgends zugesagt.
        assertTrue(quelle.contains("if (gipfel < Inselboden.MEERESSPIEGEL) {"),
                "der Riegel vor der Wasserspanne fehlt - dann bekommt setRegion auf jeder"
                        + " Insel eine Spanne, deren Oberkante unter ihrer Unterkante"
                        + " liegt");
    }

    @Test
    @DisplayName("31aw - jede Weltart hat ihr Wort in der Datei und in der Klage")
    void jedeWeltartHatIhrWort() {
        // ZWEI STELLEN JE ART, und keine davon traegt ein Typ: Der Verzweig in
        // Weltenliste.art uebersetzt das Wort aus der Datei, und die Klage zaehlt die
        // erlaubten Worte auf. Eine neue Art ohne Wort ist eine, die niemand eintragen
        // KANN - und das faellt nirgends auf, weil alles uebersetzt und jede Probe gruen
        // bleibt. Eine Art, die in der Klage fehlt, kann der Betreiber nicht erraten.
        //
        // Die Liste kommt aus der AUFZAEHLUNG und nicht aus einer Abschrift: Eine
        // handgeschriebene Liste hier waere die dritte Stelle, an der jemand eine Art
        // vergisst.
        String quelle = Quellen.text(datei("Weltenliste.java"));
        // Die Klage steht ueber mehrere Zeilen und mehrere Stuecke. Zusammengelegt und
        // von Anfuehrung und Plus befreit, steht sie als ein Satz da.
        String satz = quelle.lines()
                .map(String::strip)
                .reduce("", (eines, naechstes) -> eines + " " + naechstes)
                .replace("\"", "")
                .replace("+", "");
        int anfang = satz.indexOf("Erlaubt sind ");
        int ende = satz.indexOf(" - uebersprungen.", anfang);
        assertTrue(anfang > 0 && ende > anfang,
                "die Klage ueber eine unbekannte Art zaehlt die erlaubten Worte nicht"
                        + " mehr auf - dann weiss der Betreiber nicht, was er tippen"
                        + " darf");
        Set<String> inDerKlage = new TreeSet<>(List.of(satz
                .substring(anfang + "Erlaubt sind ".length(), ende)
                .replace(",", " ")
                .trim()
                .split("\\s+")));

        Set<String> erwartet = new TreeSet<>();
        for (Weltangabe.Art art : Weltangabe.Art.values()) {
            String wort = art.name().toLowerCase(java.util.Locale.ROOT);
            erwartet.add(wort);
            assertTrue(quelle.contains("case \"" + wort + "\""),
                    "die Art " + art + " hat kein Wort in Weltenliste.art - sie laesst"
                            + " sich in der config.yml gar nicht eintragen");
        }

        assertEquals(erwartet, inDerKlage,
                "die Klage nennt andere Worte als es Arten gibt - entweder fehlt eine"
                        + " neue Art oder es steht eine darin, die es nicht mehr gibt");
    }

    @Test
    @DisplayName("31ax - der Fangtausch sitzt VOR der Zahlung, und die Wache ist"
            + " angemeldet")
    void derFangtauschSitztVorDerZahlung() {
        // ZWEI ZUSAGEN, DIE KEINE PROBE SEHEN KANN, und beide haengen an derselben
        // Sache: Die Angelwache tauscht den Fang, die Verdienstwache bezahlt ihn - und
        // zwar das Material des Stapels, der dann im Netz liegt. Steht der Tausch
        // DANACH, ist die ganze Tabelle fuer den Verdienst unsichtbar: Die Lohnzeilen zu
        // den neuen Faengen waeren Zeilen, die nie greifen, und niemand saehe es. Keine
        // Probe kann das messen - dazu braeuchte sie den Ereignisbus des Servers.
        //
        // Gelesen wird die STUFE als Wort und nicht ihre Zahl: Die Zahl stuende als
        // Erwartung in dieser Tafel, und Bukkit darf sie aendern.
        Map<String, String> stufen = new TreeMap<>();
        for (String datei : List.of("Angelwache.java", "Verdienstwache.java",
                "Wettbewerbswache.java")) {
            String quelle = Quellen.text(datei(datei));
            int zweig = quelle.indexOf("public void beimFischen(PlayerFishEvent");
            assertTrue(zweig > 0, datei + " hat keinen Zweig beimFischen mehr - dann"
                    + " prueft diese Tafel die falsche Datei");
            int stufe = quelle.lastIndexOf("EventPriority.", zweig);
            assertTrue(stufe > 0, datei + ": vor beimFischen steht keine EventPriority");
            String wort = quelle.substring(stufe + "EventPriority.".length(), zweig)
                    .split("[^A-Z_]")[0];
            stufen.put(datei, wort);
        }

        assertEquals(Map.of("Angelwache.java", "HIGH",
                        "Verdienstwache.java", "MONITOR",
                        // Schritt 14: die Wertung des Angelwettbewerbs. Auch MONITOR,
                        // und aus demselben Grund wie die Zahlung: Sie liest das
                        // Material des Stapels, der NACH dem Tausch im Netz liegt.
                        // Zaehlte sie davor, waere ein Meeresherz ein Kabeljau - und
                        // die 100 Punkte der Punktetabelle waeren Punkte, die niemand
                        // je bekommt.
                        "Wettbewerbswache.java", "MONITOR"),
                stufen,
                "HIGH laeuft VOR MONITOR - der Tausch zuerst, die Zahlung und die"
                        + " Wertung danach. Steht hier etwas anderes, bezahlt die"
                        + " Lohntafel den Fang, den Vanilla gewuerfelt hat, und die"
                        + " Angeltabelle ist fuer Verdienst und Wettbewerb nicht"
                        + " vorhanden");

        // UND DIE ANMELDUNG. Eine Wache, die niemand am Server anmeldet, ist gebaut,
        // gruen geprueft und im Spiel ohne Wirkung - dieselbe Lage wie bei der
        // Truhenwache (31an) und beim Shopbuch (31au).
        String plugin = Quellen.text(datei("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("registerEvents(angelwache, this)"),
                "die Angelwache wird nicht angemeldet - dann tauscht sie nie einen Fang,"
                        + " und kein Protokoll sagt es");
        assertTrue(plugin.contains("registerEvents(wettbewerbswache, this)"),
                "die Wettbewerbswache wird nicht angemeldet - dann zaehlt kein Fang,"
                        + " jeder Lauf endet mit 0 Punkten, und kein Protokoll sagt es");
        // UND SIE IST MITFAHRER DES TAKTS. Das Feld darf null sein, also faellt ein
        // vergessener Aufruf nicht auf: Sie liefe nie, und kein Wettbewerb wuerde je
        // abgerechnet - ohne Startmeldung und ohne Zeile im Protokoll.
        assertTrue(Quellen.text(datei("Spielzeitwache.java"))
                        .contains("wettbewerbswache.imTakt()"),
                "die Wettbewerbswache ist kein Mitfahrer des Spielzeittakts - dann wird"
                        + " kein Fenster angesagt und kein Lauf abgerechnet");
        int bau = plugin.indexOf("Angelwache.ueberBukkit(");
        assertTrue(bau > 0, "der Server baut die Wache nicht mehr ueber ueberBukkit -"
                + " und nur dort steht, dass ein Fang EIN Stueck ist");
    }

    @Test
    @DisplayName("31ay - jedes Biom der Tafel hat seinen Zweig, und jeder Zweig ein Biom")
    void jedesBiomHatSeinenZweig() {
        // Die Naht zwischen Kern und Minecraft, und keine Verhaltensprobe kann sie
        // sehen: Die NAMEN stehen im Kern (Wolkenbiome), weil sie ohne Server lesbar sein
        // muessen - der Leser der config.yml prueft damit jede Zeile. Was daraus ein Biom
        // macht, steht in Biomtafel und braucht einen laufenden Server; eine Probe, die
        // das aufruft, waere ohne Server nicht moeglich.
        //
        // Beide Richtungen zaehlen. Ein Name ohne Zweig waere ein Biom, das der Befehl
        // ANBIETET und das Plugin nicht setzen kann - eine Absage mitten im Spiel, ohne
        // Grund. Ein Zweig ohne Name waere eine Zeile, die nie greift, und ein Biom in
        // der Farbtafel der Welt, das niemand waehlen darf.
        String quelle = Quellen.text(datei("Biomtafel.java"));
        var zweige = new java.util.TreeSet<String>();
        var muster = Pattern.compile("case \"([a-z_]+)\" ->");
        var treffer = muster.matcher(quelle);
        while (treffer.find()) {
            zweige.add(treffer.group(1));
        }

        assertEquals(new java.util.TreeSet<>(de.freimarken.kern.Wolkenbiome.NAMEN),
                zweige,
                "die Namen im Kern und die Zweige im Plugin muessen dieselbe Menge"
                        + " sein - sonst gibt es ein Biom, das sich anbieten aber nicht"
                        + " setzen laesst, oder umgekehrt");

        // Und die GANZE Tafel geht in die Farbtafel der Welt, nicht die eingestellte
        // Auswahl: Jene wird genau einmal beim Anlegen gefragt, und was dort fehlt,
        // laesst sich in dieser Welt nie setzen. Ein spaeter angebotenes Biom wirkte dann
        // erst, nachdem der Weltordner geloescht wurde.
        assertTrue(quelle.contains("for (String name : Wolkenbiome.NAMEN)"),
                "alle() laeuft nicht mehr ueber die ganze Tafel - dann haengt die"
                        + " Farbtafel der Welt an einer Einstellung");
    }

    @Test
    @DisplayName("31az - der Wolkengenerator leert, schaltet Vanilla ab und setzt den Spawn")
    void derWolkengenerator() {
        // Dieselbe Tafel wie 31av fuer die Inseln, und aus demselben Grund: Keine Probe
        // kann einen Generator laufen lassen - dazu braucht er ein ChunkData vom Server.
        // Vier Zusagen stehen darum als TEXT, und jede einzelne waere im Spiel teuer.
        String quelle = Quellen.text(datei("WolkenGenerator.java"));

        // (1) ERST LEEREN. Was danach steht, ist gesetzt worden; ohne das Leeren haengt
        // es davon ab, was Vanilla vorher hineingelegt hat.
        assertTrue(quelle.contains("setRegion(0, unten, 0, 16, oben, 16, Material.AIR)"),
                "der Chunk wird nicht mehr geleert");

        // (2) VANILLA GANZ AUS. Jeder der fuenf Schalter auf true legte eine Landschaft
        // in eine Welt, die aus Leere besteht - und zwar nur in neuen Chunks, also in
        // einer Welt aus zwei Haelften.
        var schalter = new java.util.TreeMap<String, String>();
        var muster = Pattern.compile(
                "public boolean (shouldGenerate\\w+)[(][^)]*[)] [{][^}]*?return (\\w+);",
                Pattern.DOTALL);
        var treffer = muster.matcher(quelle);
        while (treffer.find()) {
            schalter.put(treffer.group(1), treffer.group(2));
        }

        assertEquals(java.util.Map.of(
                        "shouldGenerateNoise", "false",
                        "shouldGenerateSurface", "false",
                        "shouldGenerateCaves", "false",
                        "shouldGenerateDecorations", "false",
                        "shouldGenerateMobs", "false",
                        "shouldGenerateStructures", "false"),
                schalter,
                "alle sechs aus. Bei den Inseln stehen Bewuchs und Tiere auf true, hier"
                        + " waere beides wirkungslos: Wenn ein Chunk entsteht, liegt"
                        + " darin kein Block - die Insel kommt erst danach aus der Hand"
                        + " des Plugins");

        // (3) DER ERSCHEINUNGSPUNKT auf der Ankunftsplattform, einen Block darueber.
        // Liegt er woanders, faellt jeder Ankommende - und Ankunftspunkt findet in acht
        // Ringen keinen festen Block, also fuehrt dorthin GAR KEINE Reise.
        assertTrue(quelle.contains("plan.ankunftsMitte() + 0.5, Wolkenboden.BODEN + 1"),
                "der Erscheinungspunkt sitzt nicht mehr auf der Ankunftsplattform");

        // (4) DER VORTEST vor der Schleife. Die Plattform liegt in vier Chunks, die Welt
        // hat 390.000; ohne ihn fragte jeder einzelne 2.560-mal nach einem Stueck, das es
        // dort nicht gibt.
        assertTrue(quelle.contains("if (!beruehrtAnkunftsfeld(chunkX, chunkZ))"),
                "der billige Vortest ist weg - dann kostet jeder leere Chunk dieser Welt"
                        + " eine Schleife ueber 256 Spalten");
    }


    @Test
    @DisplayName("31ba - der Erztausch: angemeldet, auf HIGH, und die ART wird zuerst"
            + " gefragt")
    void derErztausch() {
        // VIER ZUSAGEN, DIE KEINE VERHALTENSPROBE SEHEN KANN - und jede einzelne waere im
        // Spiel teuer.
        String quelle = Quellen.text(datei("Erzwache.java"));

        // (1) DIE STUFE DER ANMELDUNG. HIGH wie bei der Angelwache: Hier wird GEAENDERT,
        // und wer danach zusieht (MONITOR), soll das Ergebnis sehen. Gelesen wird das
        // WORT und nicht die Zahl - die Zahl stuende als Erwartung in dieser Tafel, und
        // Bukkit darf sie aendern.
        int zweig = quelle.indexOf("public void beimBilden(BlockFormEvent");
        assertTrue(zweig > 0, "Erzwache hat keinen Zweig beimBilden mehr - dann prueft"
                + " diese Tafel die falsche Datei");
        int stufe = quelle.lastIndexOf("EventPriority.", zweig);
        assertTrue(stufe > 0, "vor beimBilden steht keine EventPriority");
        assertEquals("HIGH", quelle.substring(stufe + "EventPriority.".length(), zweig)
                        .split("[^A-Z_]")[0],
                "HIGH laeuft VOR MONITOR - der Tausch zuerst, das Zusehen danach");
        assertTrue(quelle.substring(stufe, zweig).contains("ignoreCancelled = true"),
                "ohne ignoreCancelled legt die Wache ein Erz in einen Block, den ein"
                        + " anderes Plugin gerade verhindert hat");

        // (2) DIE REIHENFOLGE DER TORE. Dasselbe Ereignis bildet auch Schnee und Eis, und
        // in einem Biom wie snowy_plains faellt es waehrend eines Schneesturms fuer JEDEN
        // freien Block. Stuende die Inselabfrage davor, waere das die teuerste Zeile des
        // Servers - und keine Verhaltensprobe koennte es messen, weil beide Reihenfolgen
        // dasselbe Ergebnis geben.
        int art = quelle.indexOf("Erzwerte.istAusgang(", zweig);
        int insel = quelle.indexOf("buch.inselAn(", zweig);
        int welt = quelle.indexOf("weltschluessel.equals(", zweig);
        assertTrue(art > 0 && insel > 0 && welt > 0,
                "einer der drei Tore ist weg: Art " + art + ", Welt " + welt
                        + ", Insel " + insel);
        assertTrue(art < welt && welt < insel,
                "erst die ART, dann die WELT, dann die Insel - gefunden: Art " + art
                        + ", Welt " + welt + ", Insel " + insel);

        // (3) JEDER NAME DER AUSGELIEFERTEN TABELLE IST EIN GEGENSTAND. Material kennt
        // ohne laufenden Server keine Bloecke, aber getMaterial geht - also kann diese
        // Tafel den Tippfehler finden, den sonst erst ein Spieler findet: Ein Name, den
        // es nicht gibt, kostet SEINE Zeile, und zwar still bis zur ersten Klage im
        // Protokoll.
        for (String name : de.freimarken.kern.Erzwerte.VORGABE_TABELLE.keySet()) {
            assertNotNull(org.bukkit.Material.getMaterial(name.toUpperCase(java.util.Locale.ROOT)),
                    "Erzwerte.VORGABE_TABELLE nennt " + name + " - diesen Gegenstand"
                            + " kennt Minecraft nicht, und die Zeile faellt im Spiel"
                            + " stumm weg");
        }

        // (4) UND DIE ANMELDUNG, aus dem Zweig, der die Welt schon geprueft hat. Eine
        // Wache, die niemand am Server anmeldet, ist gebaut, gruen geprueft und im Spiel
        // ohne Wirkung - dieselbe Lage wie bei der Truhenwache (31an) und beim Shopbuch
        // (31au).
        String plugin = Quellen.text(datei("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("registerEvents(new Erzwache("),
                "die Erzwache wird nicht angemeldet - dann gibt der Generator fuer immer"
                        + " nur Kobbelstein");
        assertTrue(plugin.contains("richteErzeEin(welt)"),
                "richteErzeEin wird nicht gerufen - die Wache entsteht dann nie");
        int ruf = plugin.indexOf("richteErzeEin(welt)");
        int wolken = plugin.indexOf("private void richteWolkenEin()");
        int danach = plugin.indexOf("private void", wolken + 20);
        assertTrue(ruf > wolken && ruf < danach,
                "der Ruf steht nicht in richteWolkenEin - dort und nur dort ist"
                        + " geprueft, dass es die Welt und das Buch gibt");
    }


    @Test
    @DisplayName("31bb - jeder Gegenstand der Aufgaben und der Punktetabelle EXISTIERT")
    void jederGegenstandExistiert() {
        // Material kennt ohne laufenden Server keine Bloecke, aber getMaterial geht -
        // also kann diese Tafel den Tippfehler finden, den sonst erst ein Spieler
        // findet. Und er waere teuer: Ein verlangter Gegenstand, den es nicht gibt,
        // laesst die GANZE Herausforderung wegfallen (Aufgabenliste klagt und
        // ueberspringt sie), und eine Punktzeile faellt still weg. Beides merkt der
        // Betreiber erst, wenn ein Spieler fragt, warum eine Aufgabe fehlt.
        for (var aufgabe : de.freimarken.kern.Aufgabenwerte.VORGABE_LISTE) {
            for (String gegenstand : aufgabe.verlangt().keySet()) {
                assertNotNull(org.bukkit.Material.getMaterial(
                                gegenstand.toUpperCase(java.util.Locale.ROOT)),
                        "Die Herausforderung " + aufgabe.schluessel() + " verlangt "
                                + gegenstand + " - diesen Gegenstand kennt Minecraft"
                                + " nicht, und die ganze Aufgabe faellt im Spiel weg");
            }
        }
        for (String block : de.freimarken.kern.Punktwerte.VORGABE_TABELLE.keySet()) {
            assertNotNull(org.bukkit.Material.getMaterial(
                            block.toUpperCase(java.util.Locale.ROOT)),
                    "Die Punktetabelle nennt " + block + " - diesen Block kennt"
                            + " Minecraft nicht, und die Zeile faellt still weg");
        }

        // UND die Namen der ausgelieferten Aufgaben haben ihr Wort in der Vorlage. Fehlt
        // es, steht im Spiel ein Pfad - der Start meldet es, aber in der ausgelieferten
        // Datei ist es ein Fehler beim Abschreiben.
        String vorlage = ausgelieferte("sprache-vorlage.yml");
        for (var aufgabe : de.freimarken.kern.Aufgabenwerte.VORGABE_LISTE) {
            assertTrue(vorlage.contains("    " + aufgabe.schluessel() + ": \""),
                    "zur Herausforderung " + aufgabe.schluessel() + " fehlt die Zeile "
                            + Aufgabenname.VORSILBE + aufgabe.schluessel()
                            + " in der sprache-vorlage.yml");
        }
    }

    @Test
    @DisplayName("31bc - Zaehlung und Biomwechsel sind VERDRAHTET und arbeiten in Happen")
    void zaehlungUndBiomwechselSindVerdrahtet() {
        // ZUSAGEN, DIE KEINE VERHALTENSPROBE SIEHT. Beide Haende entstehen in
        // richteWolkenEin und werden ueber ein Buendel in den Befehl gegeben - eine
        // gebaute, gruen gepruefte Hand, die niemand verdrahtet, ist im Spiel ohne
        // Wirkung (dieselbe Lage wie bei der Truhenwache, 31an).
        String plugin = Quellen.text(datei("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("richtePflegeEin(welt);"),
                "richtePflegeEin wird nicht gerufen - dann gibt es keine Punkte und"
                        + " keinen Biomwechsel");
        int ruf = plugin.indexOf("richtePflegeEin(welt);");
        int wolken = plugin.indexOf("private void richteWolkenEin()");
        int danach = plugin.indexOf("private void", wolken + 20);
        assertTrue(ruf > wolken && ruf < danach,
                "der Ruf steht nicht in richteWolkenEin - dort und nur dort ist"
                        + " geprueft, dass es die Welt, das Buch und die Staende gibt");
        assertTrue(plugin.contains("wolkenpflege, kasse, sprache"),
                "das Buendel geht nicht in den Befehl - dann sagt /wolke punkte fuer"
                        + " immer, dass es keine Punkte gibt");

        // DIE HAPPEN. Ein Feld hat 64 Chunks mit mehr als sechs Millionen Bloecken; in
        // einem Zug gezaehlt stuende der Server. Beide Haende holen ihre Happen aus
        // DERSELBEN Chunkfolge - zwei Abschriften der Rechnung waeren zwei Orte fuer
        // denselben Fehler.
        for (String datei : java.util.List.of("Inselzaehlung.java", "Biomhand.java")) {
            String quelle = Quellen.text(datei(datei));
            assertTrue(quelle.contains("naechsterHappen("),
                    datei + " holt keinen Happen mehr - dann laeuft die Arbeit in EINEM"
                            + " Takt, und der Server steht dabei");
            assertTrue(quelle.contains("abmelden.run()"),
                    datei + " meldet seinen Zeitgeber nicht ab - er schlaegt dann fuer"
                            + " immer weiter");
            assertTrue(quelle.contains("catch (RuntimeException fehler)"),
                    datei + " fasst den Takt nicht in try - eine Ausnahme in einem"
                            + " getakteten Auftrag meldet Bukkit NICHT ab, sie kaeme bei"
                            + " jedem Tick wieder");
        }

        // DER SCHNAPPSCHUSS und die HOEHENGRENZE. Ohne beides liest ein Chunk 98.304
        // Blockobjekte, von denen in dieser Welt fast alle Luft sind.
        String zaehlung = Quellen.text(datei("Inselzaehlung.java"));
        assertTrue(zaehlung.contains("getChunkSnapshot(false, false, false)"),
                "die Zaehlung liest keinen Schnappschuss mehr");
        assertTrue(zaehlung.contains("schnitt.getHighestBlockYAt(x, z)"),
                "die Zaehlung laeuft bis zur Welthoehe statt bis zum hoechsten Block -"
                        + " ueber einer Wolkeninsel ist alles Luft");

        // UND DIE BIOMZELLE: In Schritten von 4, denn so legt Minecraft Biome ab. Ein
        // setBiome je Block waere derselbe Vorgang 64-mal.
        String biome = Quellen.text(datei("Biomhand.java"));
        assertTrue(biome.contains("x += ZELLE") && biome.contains("y += ZELLE")
                        && biome.contains("z += ZELLE"),
                "die Biomhand setzt nicht mehr in Zellenschritten");
    }

    @Test
    @DisplayName("31cq - jede Grenze der Rangleiter hat im Spielmodul einen LESER")
    void jedeRanggrenzeHatEinenLeser() {
        // DIE ZUSAGE STEHT IM JAVADOC VON BEKANNTE_ZAHLEN und hatte bis heute keine
        // Probe: "Ein Name ohne Leser waere ein Recht, das vergeben wird und nichts tut."
        // Genau so sieht es im Spiel aus: Der Betreiber traegt heimatpunkte: 3 ein, das
        // Plugin vergibt freimarken.heimatpunkte.3 - und niemand fragt je danach. Kein
        // Fehler im Protokoll, keine rote Probe, nur eine Zeile ohne Wirkung.
        //
        // Gesucht wird die VORSILBE mit Punkt am Ende, denn genau so liest Rangzahl:
        // Ein Leser, der freimarken.parzellen (ohne Punkt) schriebe, faende auch
        // freimarken.parzellenzahl.
        StringBuilder ohneLeser = new StringBuilder();
        for (String name : new java.util.TreeSet<>(
                de.freimarken.kern.Rangwerte.BEKANNTE_ZAHLEN)) {
            String vorsilbe = "\"" + de.freimarken.kern.Rangwerte.VORSILBE + name
                    + ".\"";
            boolean gefunden = false;
            for (Path datei : Quellen.alle()) {
                if (Quellen.text(datei).contains(vorsilbe)) {
                    gefunden = true;
                    break;
                }
            }
            if (!gefunden) {
                ohneLeser.append(ohneLeser.isEmpty() ? "" : ", ").append(name);
            }
        }
        assertEquals("", ohneLeser.toString(),
                "diese Grenzen stehen in Rangwerte.BEKANNTE_ZAHLEN, aber kein Zweig des"
                        + " Spielmoduls nennt ihre Vorsilbe - ein Rang, der sie hebt,"
                        + " hebt nichts: " + ohneLeser);

        // UND DIE GEGENRICHTUNG: Was Rangzahl liest, muss die Leiter auch vergeben
        // koennen. Eine Vorsilbe ohne Namen in BEKANNTE_ZAHLEN waere eine Grenze, die
        // nur die Rechteverwaltung heben kann und kein Rang - und die Datei wiese jeden
        // Versuch mit "kennt das Programm nicht" ab.
        java.util.regex.Matcher sucher = java.util.regex.Pattern
                .compile("\"freimarken\\.([a-z]+)\\.\"")
                .matcher(Quellen.text(datei("ParzellenBefehle.java"))
                        + Quellen.text(datei("WerderBefehle.java"))
                        + Quellen.text(datei("WolkeBefehle.java"))
                        + Quellen.text(datei("FreistadtBefehle.java"))
                        + Quellen.text(datei("HeimatBefehle.java")));
        java.util.Set<String> gelesen = new java.util.TreeSet<>();
        while (sucher.find()) {
            if (!"extra".equals(sucher.group(1))) {
                gelesen.add(sucher.group(1));
            }
        }
        assertFalse(gelesen.isEmpty(),
                "keine einzige Vorsilbe gefunden - dann prueft diese Tafel nichts");
        assertEquals(new java.util.TreeSet<>(
                        de.freimarken.kern.Rangwerte.BEKANNTE_ZAHLEN), gelesen,
                "die Grenzen, die Rangzahl LIEST, und die, die ein Rang VERGEBEN kann,"
                        + " sind nicht dieselben. Dann gibt es entweder ein Recht ohne"
                        + " Leser oder eine Grenze, die kein Rang heben kann.");
    }

    @Test
    @DisplayName("31cy - jedes Recht, das eine ausgelieferte Datei NENNT, gibt es auch")
    void jedesGenannteRechtGibtEs() {
        // FUND VOM 20.11.2026, Teil H: Der Kommentar an inseln.hoechstzahl nannte
        // "freimarken.werder.anzahl.<n> setzt die Grenze fuer einen Rang". Gelesen wird
        // freimarken.inseln.<n>. Wer dem Kommentar folgte, vergab ein Recht, nach dem
        // niemand fragt - und sah einen Rang, der nicht wirkt. Rot wurde dabei nichts:
        // Ein Kommentar ist fuer den Uebersetzer Luft.
        //
        // Das ist die Gegenrichtung zu 31al: Jene prueft, dass jedes GEFRAGTE Recht
        // angemeldet ist. Diese prueft, dass jedes GENANNTE Recht gefragt wird.
        var genannt = new java.util.TreeSet<String>();
        // Die NEGATIVE Umschau ist noetig: Ohne sie faende das Muster auch
        // "de.freimarken.paper.FreimarkenPlugin" in der main-Zeile der plugin.yml - ein
        // Klassenname und kein Recht.
        //
        // GESCHAERFT am 28.11.2026 [Schritt 17]: auch nicht nach Bindestrich, Ziffer
        // oder Schraegstrich. Die Adresse der Spielerseite in verknuepfung.adresse
        // ("https://die-freimarken.mc.friedrich-...") traf sonst als Recht
        // "freimarken.mc.friedrich" - ein Hostname und kein Recht. Gemessen am selben
        // Tag: Ueber alle drei Dateien verliert das Muster damit GENAU diesen einen
        // Treffer und keinen sonst (config.yml 35 -> 34, plugin.yml 81, Vorlage 11).
        // Ein Recht steht in diesen Dateien nie hinter einem dieser Zeichen.
        var muster = Pattern.compile(
                "(?<![a-zA-Z0-9.\\-/])freimarken\\.[a-z][a-z0-9.]*(?:<[a-z]+>)?");
        for (String name : List.of("config.yml", "plugin.yml", "sprache-vorlage.yml")) {
            var suche = muster.matcher(ausgelieferte(name));
            while (suche.find()) {
                String rein = suche.group();
                int klammer = rein.indexOf('<');
                if (klammer >= 0) {
                    rein = rein.substring(0, klammer);
                }
                while (rein.endsWith(".")) {
                    rein = rein.substring(0, rein.length() - 1);
                }
                // Eine Zahl am Ende ist ein WERT und kein Rechtename:
                // freimarken.parzellen.8 ist die Vorsilbe freimarken.parzellen. mit 8.
                genannt.add(rein.replaceAll("\\.[0-9]+$", ""));
            }
        }
        assertTrue(genannt.size() > 10,
                "nur " + genannt.size() + " Rechte in den Dateien gefunden - dann"
                        + " prueft diese Tafel fast nichts: " + genannt);

        var angemeldet = new java.util.TreeSet<String>();
        for (String zeile : ausgelieferte("plugin.yml").split("\n", -1)) {
            if (zeile.startsWith("  freimarken.") && zeile.endsWith(":")) {
                angemeldet.add(zeile.strip().substring(0, zeile.strip().length() - 1));
            }
        }

        var ohneLeser = new java.util.TreeSet<String>();
        for (String recht : genannt) {
            if (angemeldet.contains(recht)
                    || RECHTE_VORSILBEN.contains(recht + ".")) {
                continue;
            }
            // UNTER einer Vorsilbe steht ein frei gewaehlter Schluessel der
            // config.yml, und eine ausgelieferte Datei darf ihn NENNEN: Der
            // Kommentar bei welten.premium sagt "fuer vogtei also
            // freimarken.welt.vogtei", und das ist die Zeile, die der Betreiber
            // kopiert. Geprueft werden kann hier nur die Vorsilbe - was dahinter
            // steht, weiss erst die Datei, die die Welten fuehrt. Dass vogtei
            // DORT wirklich steht, haelt WeltenlisteTest mit der Namensliste.
            if (RECHTE_VORSILBEN.stream().anyMatch(recht::startsWith)) {
                continue;
            }
            ohneLeser.add(recht);
        }
        assertEquals(java.util.Set.of(), ohneLeser,
                "diese Rechte nennen die ausgelieferten Dateien, und es gibt sie nicht -"
                        + " weder als angemeldetes Recht (plugin.yml) noch als Vorsilbe"
                        + " einer Rangzahl. Wer dem Kommentar folgt, vergibt sie und"
                        + " nichts geschieht: " + ohneLeser);
    }

    @Test
    @DisplayName("31db - der Baum von /rang wird gebaut, angemeldet und misst ueber den"
            + " Aufstiegslauf")
    void rangbefehlIstVerdrahtet() {
        // ZWEI ZUSICHERUNGEN, und keine Verhaltensprobe sieht eine davon:
        //
        // 1. GEBAUT UND ANGEMELDET. Ein Baum, den niemand bei Paper anmeldet, ist der
        //    Fall, den dieses Projekt dreimal hatte (Truhenwache 31an, Shopbuch 31au,
        //    Erzwache): gebaut, gruen geprueft, ohne Wirkung. Hier waere er besonders
        //    bitter - /rang ist der Grund, aus dem die Rangwerbung in der config.yml
        //    seit dem 20.11.2026 ueberhaupt auf einen Befehl verweisen darf.
        // 2. DIE MESSTUER, ueber die BAUZEILE. Wer das Lambda auf eine leere Karte
        //    setzt, bekommt keine rote Probe: Die Auskunft zeigte dann jede Bedingung
        //    als offen, und ein Buerger laese, ihm fehlten vierzig Stunden. Dieselbe
        //    Schaerfung wie bei 31cv.
        String plugin = plugintext();

        assertTrue(plugin.contains("new RangBefehle(new Rangschau(rangablage,"),
                "/rang steht nicht auf der Rangablage und dem geteilten"
                        + " Wirtschaftsstand des Plugins");
        // DIE GRENZE DIESER ZEILE, gemessen am 20.11.2026 (Einspritzungsfall F8): Wer
        // die Anmeldung in ein "if (sprache == null)" huellt, laesst den TEXT stehen -
        // und dieses contains bleibt gruen, waehrend der Befehl im Spiel fehlt. Eine
        // Quelltexttafel sieht Text und keine Erreichbarkeit; javac sagt zu totem Code
        // in einem solchen Zweig nichts. Gefangen wird dieser Fall im STARTLAUF: Ohne
        // Anmeldung fehlt "freimarken:rang" in der Zeile "Befehle angemeldet: ...", und
        // die Konsole bekommt auf /rang Brigadiers englische Zeile statt des eigenen
        // Satzes. Beides ist am 20.11. mit und ohne Einspritzung gemessen worden.
        assertTrue(plugin.contains("verzeichnis.register(rangBefehle().rang(),"),
                "der Baum von /rang wird nicht angemeldet - dann gibt es den Befehl im"
                        + " Spiel nicht, und die Rangwerbung verweist wieder auf etwas,"
                        + " das niemand finden kann");
        var messtuer = java.util.regex.Pattern
                .compile("new Rangschau\\([^;]*messeFuer\\(wer, gebraucht\\)")
                .matcher(plugin);
        assertTrue(messtuer.find(),
                "/rang misst seine Bedingungen nicht ueber den Aufstiegslauf - und das"
                        + " ist die EINE Stelle, die messen darf");
    }

    @Test
    @DisplayName("31dd - die acht Rollen der Farbwelt und die Saetze kennen sich")
    void rollenUndSaetzeKennenSich() {
        // DREI LISTEN FUER EINE SACHE, und sie koennen auseinanderlaufen: Farbtafel.ROLLEN
        // (das Programm), der Block farben: der ausgelieferten Datei (Probe 2b haelt ihn
        // dagegen) und das Muster FARBTAG_IM_SATZ dieser Datei. Das Muster ist von Hand
        // ausgeschrieben, weil ein Muster kein Java ausfuehrt - also haelt diese Tafel es
        // gegen die Liste.
        //
        // Und die andere Richtung: Jede Rolle muss in den ausgelieferten SAETZEN wirklich
        // vorkommen. Eine Rolle, die niemand benutzt, ist eine Einstellung ohne Wirkung -
        // der Betreiber aendert sie und nichts geschieht.
        for (String rolle : Farbtafel.ROLLEN) {
            assertTrue(FARBTAG_IM_SATZ.matcher("<" + rolle + ">").find(),
                    "<" + rolle + "> fehlt im Muster FARBTAG_IM_SATZ - ein Satz mit"
                            + " dieser Rolle im Programm waere damit unsichtbar");
        }

        String vorlage = ausgelieferte("sprache-vorlage.yml");
        var ohneSatz = new TreeSet<String>();
        for (String rolle : Farbtafel.ROLLEN) {
            // Gezaehlt wird das SCHLIESSENDE Tag: Das oeffnende steht auch im Block
            // farben: als Kommentar und im Kopf der Datei, das schliessende nur in einem
            // Satz.
            if (!vorlage.contains("</" + rolle + ">")) {
                ohneSatz.add(rolle);
            }
        }
        assertEquals(new TreeSet<String>(), ohneSatz,
                "diese Rollen benutzt kein ausgelieferter Satz - eine Farbe, die der"
                        + " Betreiber aendern kann, ohne dass sich etwas aendert");
    }

    @Test
    @DisplayName("31dc - der Weg vom NAMEN zur Kennung fragt hasPlayedBefore, und zwar"
            + " an einer Stelle")
    void jederWegZurKennungFragtHasPlayedBefore() {
        // GEFUNDEN AM 20.11.2026, beim Bau von /freimarken geld: Diese Methode stand
        // ZWEIMAL wortgleich im Projekt, privat in BlockBefehle und in ShopBefehle, mit
        // derselben Begruendung in zwei Javadocs. Der Geldzweig haette sie zum dritten
        // Mal gebraucht.
        //
        // Keine Verhaltensprobe kann sie pruefen: Sie ruft Bukkit statisch und laeuft
        // ohne Server nicht. Was sie zusichert, ist aber genau die Art Zusage, die teuer
        // ist - getOfflinePlayer(String) gibt NIEMALS null, sondern erfindet fuer einen
        // unbekannten Namen eine frische Kennung. Ohne hasPlayedBefore() buchte ein
        // Tippfehler auf ein Geisterkonto, das die Kasse samt Startguthaben anlegt.
        var mitSchranke = new TreeSet<String>();
        for (var datei : Quellen.alleDateien()) {
            if (!datei.getFileName().toString().endsWith(".java")) {
                continue;
            }
            if (Quellen.text(datei).contains("hasPlayedBefore()")) {
                mitSchranke.add(datei.getFileName().toString());
            }
        }

        assertEquals(new TreeSet<>(Set.of("Spielername.java")), mitSchranke,
                "Die Schranke gegen die erfundene Kennung gehoert an EINE Stelle. Steht"
                        + " sie nirgends, bucht ein Tippfehler auf ein Konto, das es nie"
                        + " gab; steht sie an zwei Stellen, verliert eine davon sie"
                        + " eines Tages - und niemand legt die beiden nebeneinander.");

        String spielername = Quellen.text(Quellen.alleDateien().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("Spielername.java"))
                .findFirst().orElseThrow());
        int methode = spielername.indexOf("kennungAuchAbwesend");
        assertTrue(methode >= 0, "kennungAuchAbwesend fehlt in Spielername");
        assertTrue(spielername.indexOf("hasPlayedBefore()", methode) >= 0,
                "die Schranke steht nicht IN kennungAuchAbwesend - und das ist die"
                        + " Methode, die aus einem getippten Namen eine Kennung macht");
    }

    @Test
    @DisplayName("31dg - die Hand baut das Menue FUER DIESEN Spieler")
    void handNimmtDieGefilterteTafel() {
        // DER FILTER IST GEBAUT UND GRUEN GEPRUEFT - hier haengt er an [21.11.2026].
        // MenuetafelTest 11 bis 13 halten, dass fuerRechte richtig auswaehlt; dass die
        // HAND das Ergebnis nimmt, hielt nichts. Nimmt jemand den Aufruf heraus
        // (Menuetafel sichtbar = tafel), bleibt der ganze Lauf gruen, und das Menue
        // bietet wieder jedem alles an - ein Klick auf einen Befehl, den requires
        // VERBIRGT, endet in Brigadiers englischer Zeile.
        //
        // Gemessen in der Einspritzungsrunde vom 21.11.2026: Dieser Fall war der EINZIGE
        // von zwanzig, den keine Probe fing. Die Hand liegt hinter
        // Bukkit.createInventory, also kommt dort keine hin - darum eine Tafel, wie bei
        // der Truhenwache (31an) und der Rangwache (31cr).
        String hand = Quellen.text(datei("Menuehand.java"));

        assertTrue(hand.contains("tafel.fuerRechte(wer::hasPermission)"),
                "die Hand baut das Menue nicht fuer DIESEN Spieler - dann sieht jeder"
                        + " jeden Eintrag, auch den, den er nicht tippen darf");
        // UND die gefilterte Tafel muss in den HALTER gehen, nicht nur ins Inventar: Die
        // Wache liest sie von dort wieder heraus, und nur deshalb ist ein weggefallenes
        // Fach auch per Klick unbekannt.
        assertTrue(hand.contains("new Menuehalter(sichtbar, "),
                "der Halter bekommt die ungefilterte Tafel - dann findet die Wache den"
                        + " Eintrag doch und fuehrt den Befehl aus");
    }

    @Test
    @DisplayName("31dh - wer Anwesende anmeldet, raeumt sie auch weg")
    void werAnmeldetRaeumtAuchWeg() {
        // DIE TABELLE DER ANWESENDEN IST STATISCH, also lebt ein Eintrag ueber die
        // Klassengrenze hinaus [21.11.2026]. Eine Probe, die "Anna" anmeldet und nicht
        // aufraeumt, laesst eine FREMDE Probendatei mit ihrer eigenen Anna auf den
        // falschen Spieler stossen - und die rote Meldung nennt die Datei, die es
        // ABBEKOMMEN hat, nicht die, die es verursacht. Genau so geschehen: Eine neue
        // Probe in RegelnBefehlTest machte WolkeBefehlTest rot.
        //
        // Die drei Dateien, die anmelden schon vorher riefen, halten die Regel von
        // selbst - sie war gelebte Praxis und nur unverbuergt.
        List<Path> proben = Quellen.alleProben();
        assertFalse(proben.isEmpty(), "der Probenbaum wurde nicht gefunden - dann laeuft"
                + " diese Tafel leer und gruen");

        List<String> ohneAufraeumen = new ArrayList<>();
        for (Path probe : proben) {
            String text = Quellen.text(probe);
            if (text.contains("Serverprobe.anmelden(")
                    && !text.contains("niemandMehrDa()")) {
                ohneAufraeumen.add(probe.getFileName().toString());
            }
        }
        assertEquals(List.of(), ohneAufraeumen, "Diese Probe meldet Anwesende an und"
                + " raeumt sie nicht weg. Serverprobe.niemandMehrDa() gehoert in ihr"
                + " Vorher - sonst findet eine andere Probendatei spaeter den falschen"
                + " Spieler unter einem Namen, den sie selbst vergeben hat.");
    }

    @Test
    @DisplayName("31dk - die Rundgangswache und die Fundwache werden angemeldet, und nur bei"
            + " vorhandenen Stationen und Stellen")
    void rundgangswacheIstVerdrahtet() {
        // OHNE DIESE ZEILEN ist der ganze Rundgang unsichtbar wirkungslos: Die Ablage
        // bliebe leer, niemand saehe eine Station, und eine Rangstufe, die ihn verlangt,
        // waere unerreichbar - ohne dass eine Probe etwas davon merkt. Dieselbe
        // Fehlergestalt wie bei der Truhenwache (31an), der Rangwache (31cr), der
        // Menuewache (31de) und der Anmeldewache (31di).
        String plugin = plugintext();

        assertTrue(plugin.contains("new Rundgang(rundgangsablage, rundgangsstationen,"
                        + " uhr)"),
                "der Rundgang wird nirgends gebaut - dann ist das Feld null, und der"
                        + " Aufstiegslauf kann die Bedingung nicht messen");
        assertTrue(plugin.contains("registerEvents(rundgangswache, this)"),
                "die Rundgangswache wird nicht angemeldet - dann sieht niemand eine"
                        + " Station, und der Rundgang ist nie abgeschlossen");

        // UND NUR BEI VORHANDENEN STATIONEN: Ab Werk gibt es keine, und dann darf kein
        // Zuhoerer an jedem Schritt haengen. Dieselbe Entscheidung wie bei der Torwache.
        int schalter = plugin.indexOf("if (rundgangswache.hatStationen())");
        int anmelden = plugin.indexOf("registerEvents(rundgangswache, this)");
        assertTrue(schalter >= 0 && schalter < anmelden,
                "die Anmeldung muss INNERHALB von if (rundgangswache.hatStationen())"
                        + " stehen - sonst hoert sie jeden Schritt jedes Spielers ab,"
                        + " ohne dass es eine Station gibt");

        // UND DIE ABLAGE IN BEIDEN BETRIEBSARTEN. Fehlte sie in einem Zweig, waere
        // rundgangsablage dort null und der erste Schritt in ein Gebaeude ein Absturz.
        assertTrue(plugin.contains("rundgangsablage = new SpeicherRundgang()"),
                "ohne Datenbank gibt es keine Rundgangsablage");
        assertTrue(plugin.contains("rundgangsablage = new MariaRundgang(datenbank)"),
                "mit Datenbank gibt es keine Rundgangsablage");

        // UND DER RUNDGANG MUSS VOR DEM AUFSTIEGSLAUF STEHEN: Jener nimmt ihn als
        // fuenfte Messquelle, und ein null dort waere ein Wurf beim Start.
        assertTrue(plugin.indexOf("rundgang = new Rundgang(")
                        < plugin.indexOf("aufstiegslauf = new Aufstiegslauf("),
                "der Rundgang muss VOR dem Aufstiegslauf gebaut werden");

        // DIE FUEHRUNG [05.12.2026]: Ohne diese Zeilen gaebe es keine Spur und keine
        // Anzeige - und kein Probenlauf merkte es, denn der Takt laeuft nur im Server.
        // Gebaut aus den GELESENEN Wegen und Werten, an die Wache gereicht (sonst zeigte
        // die Spur weiter auf eine erreichte Station), angemeldet und mit Zeitgeber. Der
        // Zeitgeber steht innerhalb von if (rundgangswache.hatStationen()) und nur bei
        // laeuft(); ANGEMELDET wird sie davor, also immer: /rundgang legt auch ohne
        // geladene Welt einen Stand an, und nur ihr Quit-Zuhoerer raeumt ihn wieder weg.
        assertTrue(plugin.contains("rundgangsfuehrung = new Rundgangsfuehrung(rundgang,"
                        + " rundgangswege,"),
                "die Fuehrung wird nirgends gebaut - oder nicht aus den gelesenen Wegen");
        // Die Wache nimmt die Fuehrung als Pflicht - die einzige in Reichweite.
        assertTrue(plugin.contains("new Rundgangswache(rundgang, rundgangsort, sprache,"),
                "die Wache bekommt die Fuehrung nicht - die Spur zeigte nach dem Betreten"
                        + " weiter auf die erreichte Station");
        int fuehrungAnmelden = plugin.indexOf("registerEvents(rundgangsfuehrung, this)");
        int fuehrungSchalter = plugin.indexOf("if (rundgangsfuehrung.laeuft())");
        int fuehrungTakt = plugin.indexOf("runTaskTimer(this, rundgangsfuehrung::imTakt,");
        int fuehrungGebaut = plugin.indexOf("rundgangsfuehrung = new Rundgangsfuehrung(");
        assertTrue(fuehrungGebaut < fuehrungAnmelden && fuehrungAnmelden < schalter,
                "die Fuehrung wird nicht angemeldet, oder erst im Block der Wache - dann"
                        + " blieben ohne geladene Welt die Staende von /rundgang liegen");
        assertTrue(schalter < fuehrungSchalter && fuehrungSchalter < fuehrungTakt,
                "der Zeitgeber der Fuehrung steht nicht innerhalb von"
                        + " if (rundgangsfuehrung.laeuft()) im Block der Wache");
        assertTrue(plugin.contains("rundgangswege = stationen.wege();")
                        && plugin.contains("rundgangsfuehrungswerte = stationen.fuehrung();"),
                "Wege und Fuehrung werden gelesen, aber nie uebernommen");
        assertTrue(plugin.contains("rundgangsfuehrung.allesAus();"),
                "beim Abschalten blieben die Anzeigen stehen");

        // DIE FUNDSTUECKE [05.12.2026], dieselbe Gestalt: Ohne diese Zeilen staenden die
        // Stellen im Verzeichnis, und kein Klick und kein Schritt kaeme beim Fundbuch an.
        // Das Buch selbst steht IMMER (/funde fragt es auch ohne Stellen), die Wache nur
        // bei vorhandenen Stellen.
        assertTrue(plugin.contains("fundbuch = new Fundbuch(fundablage,"
                        + " fundliste.verzeichnis(), fundliste.werte(),"),
                "das Fundbuch wird nirgends gebaut - oder nicht aus der gelesenen Liste");
        int fundschalter = plugin.indexOf("if (fundwache.hatStellen())");
        int fundanmelden = plugin.indexOf("registerEvents(fundwache, this)");
        assertTrue(fundschalter >= 0 && fundschalter < fundanmelden,
                "die Fundwache wird nicht angemeldet, oder nicht innerhalb von"
                        + " if (fundwache.hatStellen())");
        assertTrue(plugin.contains("fundablage = new SpeicherFunde()"),
                "ohne Datenbank gibt es keine Fundablage");
        assertTrue(plugin.contains("fundablage = new MariaFunde(datenbank)"),
                "mit Datenbank gibt es keine Fundablage");
        assertTrue(plugin.contains("fundliste = Fundliste.ausKonfiguration(getConfig(),"
                        + " kanten,"),
                "die Fundstuecke werden nicht gelesen - oder nicht mit den Kanten der Welten");

        // DIE RENNEN [05.12.2026], dieselbe Gestalt: Ohne diese Zeilen staenden die Strecken
        // im Verzeichnis, und kein Schritt und kein Boot kaeme bei der Rennleitung an. Die
        // Leitung hoert nur bei vorhandenen Strecken zu; ihre Boote verschwinden beim
        // Abschalten. Den Mitfahrer im Takt haelt die Ernte ueber schlag().
        int rennschalter = plugin.indexOf("if (rennleitung.hatStrecken())");
        int rennanmelden = plugin.indexOf("registerEvents(rennleitung, this)");
        assertTrue(rennschalter >= 0 && rennschalter < rennanmelden,
                "die Rennleitung wird nicht angemeldet, oder nicht innerhalb von"
                        + " if (rennleitung.hatStrecken())");
        assertTrue(plugin.contains("rennablage = new SpeicherRennen()"),
                "ohne Datenbank gibt es keine Rennablage");
        assertTrue(plugin.contains("rennablage = new MariaRennen(datenbank)"),
                "mit Datenbank gibt es keine Rennablage");
        assertTrue(plugin.contains("rennliste = Rennliste.ausKonfiguration(getConfig(),"
                        + " kanten,"),
                "die Rennen werden nicht gelesen - oder nicht mit den Kanten der Welten");
        assertTrue(plugin.contains("rennleitung.beende();"),
                "beim Abschalten blieben die Rennboote liegen");
        assertTrue(plugin.contains("Rennbuch rennbuch = new Rennbuch(rennablage,"
                        + " rennliste.verzeichnis(), rennliste.werte(),"),
                "das Rennbuch wird nirgends gebaut - oder nicht aus der gelesenen Liste");
    }

    @Test
    @DisplayName("31dl - die Startpruefung der Stationszeilen ist ueberhaupt GEBAUT")
    void stationenOhneWortWerdenGenannt() {
        // DREI STELLEN SAGEN DIESE PRUEFUNG ZU: Stationssatz ("beim Start wird gefragt,
        // ob jede Station ihre zwei Zeilen hat"), der Kommentar der config.yml ("Das
        // Startprotokoll nennt jede Station, die ihre Zeilen nicht hat") und die
        // Rechenprobe des Lesers. Eine Zusage ohne Bau waere hier besonders teuer: Der
        // Betreiber erfaehrt sonst erst von einem Spieler, dass in seinem Zunfthaus ein
        // Pfad steht.
        //
        // NUR DIE EXISTENZ, nicht der Aufruf [21.11.2026]: Dass jede nenne*-Pruefung
        // auch GERUFEN wird, haelt 31ab - generisch und fuer alle. Beides hier zu
        // pruefen war ein doppelter Riegel, und zwei Pruefungen fuer denselben Fall
        // machen sich unpruefbar (gemessen: Die Einspritzung "Aufruf entfernt" wurde von
        // beiden gefangen). Was 31ab NICHT deckt, ist die fehlende Methode selbst: Dann
        // findet sie dort niemand, und die Tafel ist gruen.
        assertTrue(plugintext().contains("private void nenneStationenOhneWort()"),
                "die zugesagte Startpruefung fehlt - drei Kommentare versprechen sie");
    }

    @Test
    @DisplayName("31dn - die Anmeldung entsteht VOR dem Handel und VOR dem Aufstiegslauf")
    void anmeldungStehtVorIhrenVerbrauchern() {
        // GEMESSEN IM STARTLAUF vom 21.11.2026, und nur dort zu sehen: Die Zuweisung
        // stand hinter richteShopsEin(). Shophandel bekam ein null, warf im
        // Konstruktor - und Paper schaltete das ganze Plugin ab ("Error occurred while
        // enabling Freimarken"). Alle 4786 Proben waren gruen: Jede baut den Handel
        // selbst und gibt ihm, was er braucht. Die REIHENFOLGE im onEnable prueft kein
        // Probenlauf, sondern ein Start - oder diese Tafel.
        //
        // Dieselbe Fehlergestalt wie bei der Rangwache und ihrer Ablage (31cr, "die
        // Wache muss NACH der Ablage entstehen"), nur eine Stufe hoeher: Dort ging es um
        // zwei Zeilen derselben Methode, hier um zwei Methoden des Starts.
        String plugin = plugintext();

        int anmeldung = plugin.indexOf("anmeldung = new Anmeldung(");
        assertTrue(anmeldung >= 0, "die Anmeldung wird nirgends gebaut");
        assertTrue(anmeldung < plugin.indexOf("richteShopsEin();"),
                "die Anmeldung muss VOR richteShopsEin() stehen - jener baut den"
                        + " Shophandel, und der verlangt sie im Konstruktor. Dahinter"
                        + " bekommt er null, und Paper schaltet das Plugin ab.");
        assertTrue(anmeldung < plugin.indexOf("regelnBefehle()"),
                "die Anmeldung muss VOR regelnBefehle() stehen - jener Baum braucht sie"
                        + " fuer die Weiche zwischen Lesefenster und Anmeldeformular");
    }

    @Test
    @DisplayName("31dm - das Formular gibt den JA-Knopf als ERSTEN an confirmation")
    void jaKnopfStehtVorn() {
        // DIE EINE ZEILE, DIE KEINE PROBE SEHEN KANN. Die Reihenfolge der zwei Knoepfe
        // ist an der NAHT geprueft (RegelnBefehlTest 9 sieht, was das Formular
        // hereingibt) - aber Formularhand ist die einzige Klasse des Plugins ohne
        // Zeugen: Die Dialog-API stirbt auf dem Probenklassenpfad im
        // Klasseninitialisierer. Vertauscht man hier die Argumente, stimmt der Knopf
        // "Spaeter" zu und "Ich nehme an" schliesst nur - ein Fenster, das das Gegenteil
        // tut, und der ganze Lauf bleibt gruen.
        //
        // Gemessen in der Einspritzungsrunde vom 21.11.2026: Dieser Fall war der EINZIGE
        // von dreissig, den nichts fing. Dieselbe Fehlergestalt wie bei Menuehand
        // (31dg), nur dass der Anschluss hier eine ARGUMENTREIHENFOLGE ist.
        String hand = Quellen.text(datei("Formularhand.java"));

        assertTrue(hand.contains("DialogType.confirmation(ja, nein)"),
                "der JA-Knopf muss der ERSTE sein: DialogType.confirmation(ja, nein)."
                        + " Vertauscht stimmt der Spaeter-Knopf zu.");
        // UND DIE TAT HAENGT AM JA-KNOPF, nicht am anderen: Ein Befehl am
        // Nein-Knopf liesse das Schliessen zustimmen.
        int jaKnopf = hand.indexOf("ActionButton ja = ");
        int tat = hand.indexOf("DialogAction.staticAction(ClickEvent.runCommand(");
        int neinKnopf = hand.indexOf("ActionButton nein = ");
        assertTrue(jaKnopf >= 0 && tat > jaKnopf && tat < neinKnopf,
                "DialogAction.staticAction(ClickEvent.runCommand(...)) muss am JA-Knopf"
                        + " stehen und vor dem Nein-Knopf - sonst tippt das Schliessen"
                        + " den Befehl");

        // KEIN commandTemplate OHNE $( IM GANZEN PLUGIN [Probeserver Paper 26.3,
        // 08.12.2026]: commandTemplate nimmt nur eine Vorlage mit $(variable) und wirft
        // bei einem festen Befehl "No variables in macro". Das Anmeldeformular kam
        // dadurch bei keinem Spieler als Fenster, und der Lauf war gruen, weil die
        // Dialog-API auf dem Probenklassenpfad nie gebaut wird. Jede Gestalt zaehlt:
        // DialogAction.commandTemplate(...), ein statischer Import und ::commandTemplate.
        List<Path> dateien = Quellen.alle();
        assertFalse(dateien.isEmpty(), "die Quellen des Plugins wurden nicht gefunden -"
                + " die Tafel liefe leer und gruen");
        List<String> funde = new ArrayList<>();
        for (Path datei : dateien) {
            String text = Quellen.text(datei);
            for (int stelle = text.indexOf("commandTemplate"); stelle >= 0;
                    stelle = text.indexOf("commandTemplate", stelle + 1)) {
                int ende = text.indexOf(';', stelle);
                String aufruf = text.substring(stelle, ende < 0 ? text.length() : ende);
                boolean verweis = stelle >= 2 && text.startsWith("::", stelle - 2);
                if (verweis || !aufruf.contains("$(")) {
                    funde.add(datei.getFileName() + ": " + aufruf.strip());
                }
            }
        }
        assertTrue(funde.isEmpty(), "commandTemplate ohne $(variable) wirft in Paper 26.3"
                + " \"No variables in macro\" - fuer einen festen Befehl"
                + " DialogAction.staticAction(ClickEvent.runCommand(...)) nehmen: " + funde);
    }

    @Test
    @DisplayName("31di - die Anmeldewache wird angemeldet, und nur bei eingeschalteter"
            + " Anmeldung")
    void anmeldewacheIstVerdrahtet() {
        // OHNE DIESE ZEILE IST DIE GANZE ANMELDUNG UNSICHTBAR WIRKUNGSLOS - und zwar
        // schlimmer als bei den anderen Wachen: Die Ablage bliebe leer, und weil der
        // BUNDESMARKT an genau dieser Ablage haengt, saehe jeder Spieler dort eine
        // Absage, die er nicht aufheben kann. Dieselbe Fehlergestalt wie bei der
        // Truhenwache (31an), der Rangwache (31cr) und der Menuewache (31de).
        String plugin = plugintext();

        assertTrue(plugin.contains("new Anmeldung(anmeldeablage, wirtschaft, uhr)"),
                "die Anmeldung wird nirgends gebaut - dann ist das Feld null, und der"
                        + " erste Klick an einem Bundstand stuerzt ab");
        assertTrue(plugin.contains("registerEvents(new Anmeldewache("),
                "die Anmeldewache wird nicht angemeldet - dann kommt beim Beitritt kein"
                        + " Formular, und niemand kann annehmen, waehrend der"
                        + " Bundesmarkt zu bleibt");

        // UND NUR BEI an(): Aus heisst wirklich aus - kein Zuhoerer am Beitritt, kein
        // Lesen der Ablage. Dieselbe Entscheidung wie bei der Torwache (if hatTore()).
        int schalter = plugin.indexOf("if (anmeldung.an())");
        int anmelden = plugin.indexOf("registerEvents(new Anmeldewache(");
        assertTrue(schalter >= 0 && schalter < anmelden,
                "die Anmeldung der Wache muss INNERHALB von if (anmeldung.an()) stehen -"
                        + " sonst liest sie bei jedem Beitritt eine Ablage, die niemand"
                        + " braucht");

        // UND DIE ABLAGE IN BEIDEN BETRIEBSARTEN. Fehlte sie in einem Zweig, waere
        // anmeldeablage dort null und der erste Beitritt ein Absturz - auf genau dem
        // Server, auf dem man eine neue Fassung ausprobiert.
        assertTrue(plugin.contains("anmeldeablage = new SpeicherAnmeldungen()"),
                "ohne Datenbank gibt es keine Anmeldeablage");
        assertTrue(plugin.contains("anmeldeablage = new MariaAnmeldungen(datenbank)"),
                "mit Datenbank gibt es keine Anmeldeablage");
    }

    @Test
    @DisplayName("31dj - der Befehl des Annehmen-Knopfes ist ein Zweig, den es gibt")
    void knopfbefehlIstEinZweig() {
        // DER KNOPF TIPPT EINEN BEFEHL, und eine getippte Zeichenkette, die ins Leere
        // zeigt, endet in Brigadiers englischem "Unknown or incomplete command" - mitten
        // in der Zustimmung, und ohne dass eine Probe des Formulars es sehen koennte:
        // Jene prueft, WAS der Knopf tippt, nicht ob es den Zweig gibt.
        //
        // Darum baut das Formular den Befehl aus den Konstanten des Befehls
        // (ARGUMENT + " " + ANNEHMEN) statt ihn abzuschreiben, und diese Tafel haelt die
        // andere Seite: dass der Baum genau diesen Zweig traegt.
        String formular = Quellen.text(datei("Anmeldeformular.java"));
        assertTrue(formular.contains("RegelnBefehle.ARGUMENT + \" \"\n            + RegelnBefehle.ANNEHMEN")
                        || formular.contains("RegelnBefehle.ARGUMENT")
                        && formular.contains("RegelnBefehle.ANNEHMEN"),
                "der Befehl des Knopfes muss aus den Konstanten des Befehls gebaut"
                        + " werden und nicht abgeschrieben sein");

        String befehle = Quellen.text(datei("RegelnBefehle.java"));
        assertTrue(befehle.contains("Commands.literal(ANNEHMEN)"),
                "der Baum von /regeln traegt den Zweig ANNEHMEN nicht - dann zeigt der"
                        + " Knopf des Formulars ins Leere");
        assertTrue(befehle.contains(".executes(this::nimmAn)"),
                "der Zweig ANNEHMEN hat kein executes - dann endet der Knopf in"
                        + " Brigadiers englischer Meldung");
    }

    @Test
    @DisplayName("31dp - die Strukturnaht ist verdrahtet und rechnet den Versatz im Kern")
    void strukturnahtIstVerdrahtet() {
        // DER EINE TEIL, DEN KEINE PROBE ERREICHT [23.11.2026]: Was
        // Strukturgriff.AufDerWelt mit Bukkit tut, laeuft nur auf einem Server. Eine
        // gebaute, gruen geprueefte Naht ohne Verdrahtung waere unsichtbar wirkungslos
        // - dieselbe Gestalt wie bei 31an, 31au, 31cr und 31de.
        // SEIT 12.12.2026 ohne gerechnete Haeuser; die Feingriff-Naht fuer Tuer und
        // Schild ist mit ihnen gegangen (55k), die Strukturnaht bleibt.
        String plugin = plugintext();
        assertTrue(plugin.contains("altfurtaufbau.baue(bau, strukturen)"),
                "die Bauhand muss die Strukturnaht bekommen");
        // UND DIE STRUKTURNAHT: Ohne sie setzte die Bauhand gar nichts, und Handarbeit
        // ueberlebte keinen Weltverlust.
        assertTrue(plugin.contains("new Strukturgriff.AufDerWelt(welt,"),
                "richteAltfurtEin baut die Strukturnaht nicht - dann gewinnt nie eine"
                        + " gesicherte Datei, und jedes Haus bleibt gerechnet");
        assertTrue(plugin.contains("getServer().getStructureManager()"),
                "die Strukturnaht braucht Papers StructureManager - ein eigener"
                        + " NBT-Leser waere eine zweite Wahrheit ueber ein Dateiformat,"
                        + " das Mojang pflegt");

        // UND DER VERSATZ BEI DREHUNG WIRD NICHT HINTER DER NAHT GERECHNET: Minecraft
        // dreht um die gesetzte Stelle, die Ecke wandert also mit. Die vier Faelle sind
        // am laufenden Server gemessen [23.11.2026] - aber eine Rechnung, die nur ein
        // laufender Server ausfuehrt, kann keine Probe nachmessen. Sie liegt darum im
        // Kern, wo BauplanTest die vier gemessenen Zahlenpaare festhaelt.
        String strukturen = Quellen.text(datei("Strukturgriff.java"));
        assertTrue(strukturen.contains("Bauplan.setzstelleX(bereich, grad,")
                        && strukturen.contains("Bauplan.setzstelleZ(bereich, grad,"),
                "der Versatz kommt nicht aus Bauplan.setzstelleX/Z - dann steht ein"
                        + " gedrehtes Haus neben seinem Quader, und keine Probe sieht es");
        assertFalse(strukturen.contains("bereich.vonX() +")
                        || strukturen.contains("bereich.vonZ() +"),
                "Strukturgriff rechnet den Versatz selbst - dort ist er unpruefbar;"
                        + " hereingegeben wird nur die Groesse aus der Datei");

        // DIE ZWEITE ECKE VON fill IST AUSSCHLIESSEND - am laufenden Server gemessen
        // [23.11.2026]: Ohne das +1 kam ein Quader von 11x14x7 als Struktur von 10x13x6
        // heraus, bei jeder Groesse genau eine Ebene zu wenig je Achse. Eine fehlende
        // Ebene ist die halbe Wand eines Hauses, und gesehen wird es erst, wenn die
        // Datei das naechste Mal gesetzt wird.
        assertTrue(strukturen.contains("bereich.bisX() + 1")
                        && strukturen.contains("bereich.bisY() + 1")
                        && strukturen.contains("bereich.bisZ() + 1"),
                "fill nimmt die Groesse als DIFFERENZ der beiden Stellen - ohne +1 je"
                        + " Achse fehlt der gesicherten Datei eine ganze Ebene");

        // UND WELCHE DATEI, DAS ENTSCHEIDET DER KERN: Eine eigene Datei steht in der
        // Weltlage und dreht sich nicht, eine Vorlage steht in der Normlage. Wer den
        // Namen aus der einen Regel und den Grad aus der anderen nimmt, baut ein
        // verdrehtes Haus - am laufenden Server gesehen, als beides getrennt war.
        String aufbau = Quellen.text(datei("Altfurtaufbau.java"));
        assertTrue(aufbau.contains("Bauplan.Dateilage lage = Bauplan.dateilage(bau)")
                        && aufbau.contains("strukturen.setze(lage.datei(),"
                                + " bau.bereich(), lage.grad())"),
                "Datei und Drehung muessen aus EINER Hand kommen (Bauplan.dateilage)");
        assertFalse(aufbau.contains("Bauplan.drehungsgrade("),
                "die blosse Zuordnung Richtung-zu-Grad darf hier nicht gerufen werden -"
                        + " sie weiss nicht, ob dieser Bau sich ueberhaupt dreht");
    }

    @Test
    @DisplayName("31do - die Hilfe des Geldzweigs nennt das Buch der Waehrung")
    void geldhilfeNenntDasRichtigeBuch() {
        // DER WORTLAUT IST VON AUSSEN NICHT PRUEFBAR: Die Hilfezeile entsteht in einer
        // anonymen Klasse in FreimarkenPlugin.geldzweig(), und die Attrappe in
        // FreimarkenBefehlTest 44k schreibt nur "geld-hilfe:MARK" mit. Eine Zeile, die
        // das falsche Buch nennt, bleibt dort gruen - und genau so stand sie am
        // 23.11.2026 da: fuer BEIDE Waehrungen "/mark verlauf", obwohl dort nur
        // Markzeilen ankommen.
        String plugin = plugintext();
        assertTrue(plugin.contains("waehrung.verlaufsbefehl()"),
                "die Hilfezeile muss den Verlaufsbefehl der Waehrung lesen");
        assertFalse(plugin.contains("steht danach in /mark verlauf"),
                "die Hilfezeile schreibt den Befehl ab, statt ihn zu lesen - dann nennt"
                        + " sie fuer Goldmark das Markbuch");

        // UND DIE STARTZEILE NENNT BEIDE QUELLEN. Sie sagte bis zum 23.11.2026
        // ausdruecklich "allein durch Tausch", waehrend dieselbe Runde die zweite Quelle
        // gebaut hat. Wer sie liest, laesst einen Spieler 40.000 Mark tauschen, statt ihm
        // 40 Goldmark gutzuschreiben - der Rueckweg kostet ihn zwanzig Prozent.
        assertFalse(plugin.contains("allein durch Tausch"),
                "die Startzeile nennt den Tausch als EINZIGE Quelle der Goldmark, es"
                        + " gibt seit dem 23.11.2026 zwei");
        assertTrue(plugin.contains("Zu bekommen ist sie durch Tausch aus Mark"),
                "die Startzeile muss den Tausch nennen");
        assertTrue(plugin.contains("(/freimarken goldgeld)"),
                "die Startzeile muss die Buchung von Hand als zweite Quelle nennen");

        // Und das Recht, an dem beide Waehrungen haengen, beschreibt sich als beides.
        String rechte = ausgelieferte("plugin.yml");
        assertTrue(rechte.contains("Mark ODER Goldmark"),
                "die description von freimarken.geld nennt nur Mark - wer das Recht"
                        + " verteilt, liest sie, und eine Goldmark ist achthundert Mark");
    }

    @Test
    @DisplayName("31de - Menuewache, Ortsfiguren und Texteingabe sind angemeldet")
    void menuewacheIstVerdrahtet() {
        // DIE EINE ZEILE, AN DER DAS GANZE MENUEGERUEST HAENGT [21.11.2026]. Faellt sie
        // bei einem Umbau weg, bleiben MenuewacheTest, MenuetafelTest und
        // MenueBefehlTest alle gruen - und im Spiel ist /menu eine gewoehnliche Truhe:
        // Der Spieler nimmt Grasblock, Goldbarren, Smaragd und Spitzhacke heraus und
        // behaelt sie, und kein Klick fuehrt mehr einen Befehl aus. Dieselbe Lage wie
        // bei der Truhenwache (31an), beim Shopbuch (31au) und bei der Rangwache
        // (31cr): gebaut, gruen geprueft, nie angemeldet.
        assertTrue(plugintext().contains("registerEvents(new Menuewache("),
                "die Menuewache wird nicht angemeldet - dann ist jeder Gegenstand im"
                        + " Menue eine Ware, und ein Hilfetext laesst sich als Diamant"
                        + " herausnehmen");
        // DIE ORTSFIGUREN UND DIE TEXTEINGABE [07.12.2026, O1b]: Ohne Anmeldung stehen die
        // Schmiede als gewoehnliche Dorfbewohner da - Rechtsklick oeffnet ihr
        // Handelsfenster, und kein Ortsmenue geht auf. Die Wache bekommt die Ortsmenues
        // als Seitenwechsel, die Ortsmenues bekommen die Dialogeingabe.
        String plugin = plugintext();
        assertTrue(plugin.contains("registerEvents(ortsfiguren, this)"),
                "die Ortsfiguren werden nicht angemeldet - ein Klick auf den Schmied"
                        + " oeffnet dann das Handelsfenster statt des Menues");
        assertTrue(plugin.contains("ortsmenues != null ? ortsmenues"),
                "die Menuewache bekommt die Ortsmenues nicht - jeder Seitenknopf tut nichts");
        assertTrue(plugin.contains("new Dialogeingabe(sprache, spaeter, getLogger())"),
                "die Ortsmenues bekommen keine Dialogeingabe - der Gravurknopf oeffnet"
                        + " kein Fenster");
        // Und die Figur bricht den Klick ab, BEVOR das Handelsfenster aufgeht.
        String figuren = Quellen.text(Quellen.alle().stream().filter(d -> d.getFileName()
                .toString().equals("Ortsfiguren.java")).findFirst().orElseThrow());
        int klick = figuren.indexOf("public void beimKlicken(PlayerInteractEntityEvent");
        assertTrue(klick > 0, "Ortsfiguren.beimKlicken nicht gefunden");
        String kopf = figuren.substring(Math.max(0, klick - 120), klick);
        assertTrue(kopf.contains("priority = EventPriority.LOWEST"), kopf);
        int naechste = figuren.indexOf("public void", klick + 1);
        String rumpf = figuren.substring(klick, naechste < 0 ? figuren.length() : naechste);
        assertTrue(rumpf.contains("ereignis.setCancelled(true);"), rumpf);
    }

    /**
     * Die Farbwoerter, die in einem Kommentar der Sprachdatei nichts mehr zu suchen
     * haben - jedes als ganzes Wort.
     *
     * <p>Die eindeutigen stehen ganz da ({@code aqua}, {@code gelb}, {@code grau},
     * {@code gold}). {@code rot} und {@code weiss} sind zweideutig und stehen nur in
     * einer FARBWENDUNG: bei {@code rot} auch "rot der Kopf", bei {@code weiss} NICHT -
     * "weiss der Spieler nicht, wie weit er ist" ist das Verb, und davon gibt es vier
     * Stellen. Auch "keine Probe wuerde rot" meint keine Farbe. Ein Muster, das beide
     * Woerter blind trifft, waere an harmlosen Stellen rot - und das erste, was jemand
     * dann tut, ist, Zeilen auszunehmen; eine ausgenommene Zeile ist fuer immer blind.
     */
    private static final java.util.regex.Pattern FARBWORT_IM_KOMMENTAR =
            java.util.regex.Pattern.compile(
                    "\\b(aqua|cyan|gelb|gelbe[nmrs]?|grau|graue[nmrs]?|gold|golden"
                            + "|goldene[nmrs]?|gruen|gruene[nmrs]?|blau|blaue[nmrs]?"
                            + "|rote[nmrs]?)\\b"
                            + "|\\b(in|nicht)\\s+(rot|weiss)\\b"
                            + "|\\brot\\s+(der|die|das)\\b"
                            + "|\\b(fast|in|nicht)\\s+weiss\\b",
                    java.util.regex.Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("31df - kein Kommentar der Sprachdatei nennt mehr eine feste Farbe")
    void keinKommentarNenntEineFesteFarbe() {
        // DIE AUSGELIEFERTE DATEI IST DAS EINZIGE HANDBUCH, das der Betreiber hat - sie
        // wird bei jedem Start neu geschrieben. Ihr Kopf sagt zu: "Ein Satz nennt die
        // Rolle und nie einen Farbwert." Die SAETZE hielten das vom ersten Tag an; die
        // KOMMENTARE daneben nicht, und sie benutzten genau die Woerter, die jetzt
        // ROLLENNAMEN sind: "der Hinweis grau" stand fuer <fliesstext>, "der Kopf rot"
        // fuer <warnung>. Wer das liest, aendert folgerichtig die falsche Rolle - und an
        // seiner Zeile aendert sich nichts.
        //
        // ERST HINTER DEM BLOCK farben: Dort sind die Farbnamen Gegenstand der
        // Erklaerung ("Markgold, aufgehellt" sagt, WOHER der Wert kommt), und genauso im
        // Kopfabsatz, der die Vanillanamen gegen die Rollen stellt.
        List<String> zeilen = List.of(ausgelieferte("sprache-vorlage.yml").split("\n", -1));
        int abZeile = 0;
        for (int stelle = 0; stelle < zeilen.size(); stelle++) {
            if (zeilen.get(stelle).startsWith("  gedaempft:")) {
                abZeile = stelle + 1;
                break;
            }
        }
        assertTrue(abZeile > 0, "der Block farben: endet nicht mehr mit gedaempft -"
                + " dann weiss diese Tafel nicht, wo die Ausnahme aufhoert");

        // DER TREFFERTEXT und keine Zahl: Eine Zahl liesse sich hochdrehen, und wer den
        // Fund behebt, braucht die ZEILE.
        List<String> gefunden = new ArrayList<>();
        for (int stelle = abZeile; stelle < zeilen.size(); stelle++) {
            String zeile = zeilen.get(stelle);
            if (!zeile.strip().startsWith("#")) {
                continue;
            }
            var sucher = FARBWORT_IM_KOMMENTAR.matcher(zeile);
            if (sucher.find()) {
                gefunden.add((stelle + 1) + ": <" + sucher.group() + "> " + zeile.strip());
            }
        }
        assertEquals(List.of(), gefunden, "Ein Kommentar der ausgelieferten Sprachdatei"
                + " nennt eine feste Farbe. Nenne die ROLLE, die der Satz darunter"
                + " traegt (fliesstext, betont, kopf, geld, warnung, bestaetigung,"
                + " hinweis, gedaempft) - sonst aendert der Betreiber die falsche Zeile"
                + " und wundert sich, dass nichts geschieht.");
    }

    @Test
    @DisplayName("31cr - die Rangwache wird gebaut UND angemeldet")
    void rangwacheIstVerdrahtet() {
        // OHNE DIESE ZEILEN IST DIE GANZE LEITER UNSICHTBAR WIRKUNGSLOS: Teil A rechnet
        // aus, wer wohin gehoert, Teil B liest sie aus der Datei, Teil C legt den
        // erreichten Rang ab - und kein Spieler merkt davon etwas. Dieselbe Lage wie bei
        // der Truhenwache (31an), beim Shopbuch (31au) und bei der Erzwache: gebaut,
        // gruen geprueft, nie angemeldet.
        String plugin = plugintext();

        assertTrue(plugin.contains("new Rangwache("),
                "die Rangwache wird nirgends gebaut - der abgelegte Rang wird dann nie"
                        + " zu einem Recht");
        assertTrue(plugin.contains("registerEvents(rangwache, this)"),
                "die Rangwache wird nicht angemeldet - dann bekommt beim Beitritt"
                        + " niemand sein Buendel, und die Leiter ist gebaut, gruen"
                        + " geprueft und ohne Wirkung");

        // UND DIE ABLAGE IN BEIDEN BETRIEBSARTEN. Fehlte sie im fluechtigen Zweig, waere
        // rangablage dort null und der erste Beitritt ein Absturz - auf genau dem
        // Server, auf dem man eine neue Fassung ausprobiert.
        assertTrue(plugin.contains("rangablage = new SpeicherRaenge()"),
                "ohne Datenbank gibt es keine Rangablage - der erste Beitritt stuerzt ab");
        assertTrue(plugin.contains("rangablage = new MariaRaenge(datenbank)"),
                "mit Datenbank gibt es keine Rangablage");

        // DIE WACHE MUSS NACH DER ABLAGE ENTSTEHEN. Beides steht in verschiedenen
        // Schritten des Starts; stuende die Wache zuerst, bekaeme sie null und meldete
        // es erst beim ersten Beitritt - und zwar als Absturz.
        //
        // Geprueft wird die STELLE der Aufrufe in onEnable und nicht die Reihenfolge der
        // Methoden im Quelltext, denn die ist hier GENAU UMGEKEHRT: richteSpielzeitEin
        // steht weiter oben in der Datei und laeuft doch spaeter. Eine Tafel ueber den
        // Dateitext waere darum rot gewesen, obwohl alles stimmt - und das ist dieselbe
        // Falle wie bei 31ai, nur andersherum. Gemessen am 19.11.2026.
        int anfang = plugin.indexOf("public void onEnable()");
        assertTrue(anfang >= 0, "onEnable fehlt in FreimarkenPlugin");
        String start = plugin.substring(anfang);
        int ablage = start.indexOf("richteAblageEin(");
        int wache = start.indexOf("richteSpielzeitEin();");
        assertTrue(ablage >= 0 && wache >= 0,
                "einer der beiden Startschritte wird in onEnable nicht gerufen - dann"
                        + " prueft diese Tafel nichts");
        assertTrue(wache > ablage,
                "richteSpielzeitEin() laeuft vor richteAblageEin() - die Rangwache"
                        + " bekaeme dann eine Ablage, die es noch nicht gibt");
    }

    @Test
    @DisplayName("31cs - was wie ein Ereignisempfaenger aussieht, IST einer")
    void jederEmpfaengerTraegtDieMarke() {
        // DIE LUECKE, DIE 31cr OFFEN LAESST: registerEvents kann durchgehen, und die
        // Methode wird trotzdem nie gerufen - es fehlt nur das @EventHandler. Bukkit
        // meldet nichts, denn eine Wache ohne Empfaenger ist erlaubt. Die Wache ist dann
        // gebaut, gruen geprueft, ANGEMELDET und wirkungslos, und das ist die Gestalt,
        // die dieses Projekt dreimal getroffen hat (31an, 31au, die Erzwache).
        //
        // Gesucht wird in JEDER Datei, die Listener umsetzt - keine Liste von Hand, die
        // bei der naechsten Wache stehen bleibt.
        var ohneMarke = new java.util.TreeSet<String>();
        var gefundene = new java.util.TreeSet<String>();
        java.util.regex.Pattern empfaenger = java.util.regex.Pattern.compile(
                "(@EventHandler[^;{}]*?)?\\s*public void ([a-zA-Z]+)\\("
                        + "\\s*([A-Za-z]+Event)\\s+[a-zA-Z]+\\s*\\)");
        for (Path datei : Quellen.alle()) {
            String text = Quellen.text(datei);
            if (!text.contains("implements Listener")) {
                continue;
            }
            java.util.regex.Matcher sucher = empfaenger.matcher(text);
            while (sucher.find()) {
                String name = datei.getFileName().toString() + "." + sucher.group(2)
                        + "(" + sucher.group(3) + ")";
                gefundene.add(name);
                if (sucher.group(1) == null) {
                    ohneMarke.add(name);
                }
            }
        }

        // ERST DIE ZAHL DER FUNDE: Ein Muster, das nichts mehr trifft, ist eine Tafel,
        // die gruen ist, ohne etwas geprueft zu haben. Die Zahl ist absichtlich eine
        // Untergrenze und keine Gleichheit - jede neue Wache soll sie erhoehen duerfen.
        assertTrue(gefundene.size() >= 20,
                "nur " + gefundene.size() + " Ereignisempfaenger gefunden (" + gefundene
                        + ") - das Muster passt offenbar nicht mehr auf den Quelltext,"
                        + " und eine Tafel, die nur einen Teil sieht, ist schlimmer als"
                        + " keine");

        assertEquals(java.util.Set.of(), ohneMarke,
                "diese Methoden nehmen ein Bukkit-Ereignis und stehen in einer Klasse,"
                        + " die Listener umsetzt - aber ohne @EventHandler ruft sie"
                        + " niemand. Angemeldet wird die Wache trotzdem ohne Klage: "
                        + ohneMarke);
    }

    @Test
    @DisplayName("31ct - die Goldkasse steht auf den GOLDmarktabellen, in beiden Betriebsarten")
    void goldkasseAufEigenenTabellen() {
        // DER SCHLIMMSTE FEHLER DIESES BAUSCHRITTES, und er ist von aussen unsichtbar:
        // Ein new MariaKasse(datenbank, 0L) OHNE Kassentabellen.GOLDMARK legte die
        // Goldmark in die MARKtabellen. Dann addieren sich zwei Waehrungen zu einem
        // Stand - und die tragende Zusage des Buchungsbuchs ("fuer ein eroeffnetes Konto
        // ist die Summe aller Buchungen sein Stand") wuerde diesen Stand BESTAETIGEN.
        // Der Server startet, der Startbericht sagt dasselbe wie sonst, jede Probe bleibt
        // gruen: MariaGoldkasseTest prueft die Kasse unmittelbar und nicht die
        // Verdrahtung. Nur diese Tafel sieht es.
        String plugin = plugintext();

        assertTrue(plugin.contains("goldkasse = new Goldkasse("),
                "die Goldkasse wird nirgends gebaut - dann gibt es die zweite Waehrung"
                        + " nicht");
        assertTrue(plugin.contains("new MariaKasse(datenbank, 0L,"
                        + " Kassentabellen.GOLDMARK)")
                        || plugin.contains("new MariaKasse(datenbank, 0L, Kassentabellen"
                                + ".GOLDMARK)"),
                "die Goldkasse bekommt keine eigenen Tabellen - dann liegt die Goldmark"
                        + " in den MARKtabellen, beide Waehrungen addieren sich zu einem"
                        + " Stand, und die Summenprobe bestaetigt ihn");

        // UND BEIDE BETRIEBSARTEN. Fehlte sie im fluechtigen Zweig, waere goldkasse dort
        // null - und der erste Zugriff ein Absturz auf genau dem Server, auf dem man eine
        // neue Fassung ausprobiert.
        assertTrue(plugin.contains("goldkasse = new Goldkasse(new SpeicherKasse(0L))"),
                "ohne Datenbank gibt es keine Goldkasse");

        // DASS DER RIEGEL UEBERHAUPT UMGELEGT IST, prueft hier NICHTS - und das ist
        // absichtlich [gemessen 19.11.2026]: Hier stand eine Zusicherung gegen
        // "goldkasse = new MariaKasse(...)". Die Einspritzung dazu kommt gar nicht bis zu
        // einer Probe, sie scheitert am UEBERSETZER: "Inkompatible Typen: MariaKasse kann
        // nicht in Goldkasse konvertiert werden". Das Feld ist vom Typ Goldkasse, und
        // damit IST der Typ der Riegel - staerker als jede Tafel.
        //
        // Die Zusicherung war also Quelltext, der nie fallen kann, und zwei Pruefungen
        // fuer denselben Fall machen sich gegenseitig unpruefbar. Sie ist herausgenommen;
        // dieser Absatz bleibt, damit niemand sie "vergessen" nachtraegt.

        // UND DIE STAEDTEKASSE BLEIBT, WO SIE IST. Sie liegt ABSICHTLICH auf den
        // Marktabellen (siehe ihren Klassenkopf): Es ist dieselbe Waehrung, und eine
        // Stadtkennung ist nie eine Spielerkennung. Wer ihr aus Versehen die
        // Goldmarktabellen gibt, verschiebt jedes Stadtguthaben in eine andere Waehrung.
        assertTrue(plugin.contains("new Stadtkasse(new MariaKasse(datenbank, 0L))"),
                "die Staedtekasse liegt nicht mehr auf den Marktabellen - sie SOLL dort"
                        + " liegen, es ist dieselbe Waehrung");
    }

    @Test
    @DisplayName("31cu - die Wechselstube haengt an derselben Markkasse, die /mark zeigt")
    void wechselstubeAnDerRichtigenKasse() {
        // DER SCHLIMMSTE FEHLER DIESES BAUSCHRITTES, und er ist von aussen unsichtbar:
        // Die Wechselstube nimmt eine Kasse und eine Goldkasse. Die Goldkasse kann der
        // Uebersetzer nicht verwechseln - sie hat ihren eigenen Typ, das war die
        // Entscheidung aus Teil E. Die MARKKASSE aber ist einfach eine Kasse, und es
        // gibt mehrere im Plugin: die der Spieler (buch.kasse()) und die der Staedte.
        // Eine falsche hier hiesse, dass /mark tauschen von einem anderen Konto abbucht
        // als /mark anzeigt - der Spieler sieht sein Guthaben unveraendert und hat
        // trotzdem gezahlt. Jede Probe bleibt dabei gruen: Das Wechselbuch tut genau,
        // was man ihm sagt.
        String plugin = plugintext();

        assertTrue(plugin.contains("new Wechselbuch(buch.kasse(), goldkasse, wirtschaft,"),
                "die Wechselstube wird nicht mit der Spielerkasse, der Goldkasse und dem"
                        + " GETEILTEN Wirtschaftsstand gebaut - und jede dieser drei"
                        + " Verwechslungen ist lautlos: eine andere Kasse bucht vom"
                        + " falschen Konto, ein eigener Wirtschaftsstand macht das"
                        + " Neuladen der Kurse stumm");

        // UND SIE WIRD UEBERGEBEN. Das Argument ist Pflicht, aber ein null dort
        // uebersetzt - und dann stuerzt der erste /mark tauschen ab, auf dem Server und
        // nicht in einer Probe.
        // BEIDE Uebergaben in EINER Zusicherung [Teil G]: Mit dem Muenzhaus und der Rucksacknaht als achtem und neuntem
        // Argument heisst die Zeile "wechselbuch, muenzhaus);". Wer hier nur noch
        // "muenzhaus);" naegelte, striche damit die Zusage ueber die Wechselstube - und
        // genau sie ist der Fall, der beim ersten /mark tauschen abstuerzt.
        // [K4] Seit der Kosmetik folgt das Kosmetikhaus als zehntes Argument; die Zeile
        // endet darum nicht mehr nach der Rucksacknaht.
        assertTrue(plugin.contains("wechselbuch, muenzhaus, Vorratshand::fuer, kosmetikhaus,"),
                "Wechselstube, Muenzhaus, Rucksacknaht oder Kosmetikhaus werden gebaut und"
                        + " nicht an die Befehle gegeben - dann gibt es sie, und niemand"
                        + " kann sie benutzen");

        // UND DIE EINE UHR DES PLUGINS. Mit einer zweiten Uhr liefe die Tagesgrenze des
        // Wechseldeckels gegen eine andere Zeit als jede andere Tagesrechnung - und der
        // Unterschied ist in der Nacht am groessten, wenn niemand hinsieht.
        var zweiteUhr = java.util.regex.Pattern
                .compile("new Wechselbuch\\([^)]*Clock\\.")
                .matcher(plugin);
        assertFalse(zweiteUhr.find(),
                "die Wechselstube baut sich eine eigene Uhr - es gibt genau eine im"
                        + " Plugin, und die Tagesgrenze haengt an ihr");
    }

    @Test
    @DisplayName("31cv - das Muenzhaus steht auf derselben Goldkasse und misst an EINER"
            + " Stelle")
    void muenzhausVerdrahtet() {
        // DREI VERDRAHTUNGEN, und jede einzelne ist von aussen unsichtbar:
        //
        // 1. DIE GOLDKASSE. Eine zweite waere ein zweites Konto in derselben Waehrung -
        //    ein Spieler tauschte Goldmark ein und faende sie im Muenzhaus nicht wieder.
        //    Jede Probe bliebe gruen: Beide Kassen tun genau, was man ihnen sagt.
        // 2. DER WIRTSCHAFTSSTAND. Ein eigener machte das Neuladen des Katalogs stumm -
        //    derselbe Fund, den Teil F fuer die Wechselstube aufgeschrieben hat.
        // 3. DIE MESSTUER. Baut sich das Muenzhaus seine eigene Messung, urteilt ein Kauf
        //    eines Tages anders als eine Befoerderung: dieselbe Bedingung, dieselbe Zahl
        //    in der Datei, zwei verschiedene Antworten.
        String plugin = plugintext();

        assertTrue(plugin.contains("new Muenzhaus(goldkasse, wirtschaft,"),
                "das Muenzhaus steht nicht auf der Goldkasse und dem geteilten"
                        + " Wirtschaftsstand des Plugins");
        var eigeneKasse = java.util.regex.Pattern
                .compile("new Muenzhaus\\([^)]*new Goldkasse")
                .matcher(plugin);
        assertFalse(eigeneKasse.find(),
                "das Muenzhaus baut sich eine eigene Goldkasse - dann gibt es zwei"
                        + " Konten in derselben Waehrung");
        // UEBER DIE BAUZEILE und nicht als freistehende Zeile - nachgezogen am
        // 20.11.2026: Vorher waren die drei Zusicherungen voneinander unabhaengig. Wer
        // das Lambda auf "(wer, gebraucht) -> java.util.Map.of()" setzte und irgendwo
        // sonst in der Datei ein aufstiegslauf.messeFuer(wer, gebraucht) stehen liess,
        // blieb gruen - und im Spiel waere dann jeder Posten mit Bedingung dauerhaft
        // gesperrt, auch fuer den, der sie erfuellt: Eine leere Messkarte heisst
        // "gilt nicht". 31cu macht es an derselben Stelle schon richtig.
        var messtuer = java.util.regex.Pattern
                .compile("new Muenzhaus\\([^;]*messeFuer\\(wer, gebraucht\\)")
                .matcher(plugin);
        assertTrue(messtuer.find(),
                "das Muenzhaus misst seine Bedingungen nicht ueber den Aufstiegslauf -"
                        + " und das ist die EINE Stelle, die messen darf");

        // UND DIE MESSTUER GIBT ES GENAU EINMAL. Ein zweiter Messer waere genau der
        // Fall, den Punkt 3 oben beschreibt - und er stuende dann in einer anderen
        // Datei, wo niemand ihn neben diesen legt.
        int messer = 0;
        for (var datei : Quellen.alleDateien()) {
            String text = Quellen.text(datei);
            // GESCHAERFT und nicht ausgenommen: Das blosse Vorkommen der Faelle
            // traf auch MarkSatz.bedingungssatz, das je Art einen SATZ waehlt. Ein
            // MESSER liest die Zahl - er fragt die Kasse nach dem Guthaben.
            if (text.contains("case GUTHABEN -> kasse.guthaben(wer)")) {
                messer++;
            }
        }
        assertEquals(1, messer, "die Bedingungen werden an " + messer + " Stellen"
                + " gemessen - erlaubt ist genau eine (Aufstiegslauf.messe)");

        // 4. DIE KOSMETIK [Plan 15 Zeile 18a] steht auf DIESEM Muenzhaus und auf DIESER
        //    Ablage. Ein Kosmetikhaus aus einem eigenen Muenzhaus haette eine zweite
        //    Goldkasse und eine zweite Messtuer - Goldmark aus der Wechselstube faende der
        //    Kauf nicht, und eine Bedingung urteilte anders als beim Katalog. Eine eigene
        //    Ablage legte gekaufte Ware neben die, die das Freistadtbuch raeumt.
        assertTrue(plugin.contains("Muenzhaus muenzhaus = new Muenzhaus(goldkasse,"),
                "das Muenzhaus heisst nicht mehr muenzhaus - dann prueft die naechste"
                        + " Zeile ein anderes");
        assertTrue(plugin.contains("new Kosmetikhaus(muenzhaus, kosmetikablage,"),
                "die Kosmetik steht nicht auf dem Muenzhaus und der Ablage des Plugins");
        var eigenesHaus = java.util.regex.Pattern
                .compile("new Kosmetikhaus\\([^;]*new (Muenzhaus|Goldkasse|Speicher|Maria)")
                .matcher(plugin);
        assertFalse(eigenesHaus.find(), "das Kosmetikhaus baut sich ein eigenes Muenzhaus,"
                + " eine eigene Goldkasse oder eine eigene Ablage");
        int kosmetikhaeuser = 0;
        for (var datei : Quellen.alleDateien()) {
            kosmetikhaeuser += Quellen.zaehle(Quellen.text(datei), "new Kosmetikhaus(");
        }
        assertEquals(1, kosmetikhaeuser, "es gibt " + kosmetikhaeuser + " Kosmetikhaeuser"
                + " - erlaubt ist genau eines, das im Plugin");
    }

    /**
     * Die Pfade, die in {@code Wirtschaftsstand.uebernimm} mit ABSICHT nicht genannt
     * werden - mit dem Grund je Gruppe.
     *
     * <p><b>Warum es diese Liste gibt</b> [20.11.2026, Teil G]: Dieselbe Luecke ist in
     * diesem Projekt dreimal aufgefallen - die zwei Auflagenschalter (17.11.), die
     * Rangleiter (19.11.) und beim Bau des Muenzhauses ein ganzer Satz weiterer Pfade.
     * Das Fehlerbild ist jedes Mal dasselbe: Der Wert GILT nach dem Neuladen, und der
     * Befehl sagt "nichts geaendert". Keine Verhaltensprobe kann das fangen.
     *
     * <p>Ab jetzt faengt es diese Tafel, und sie prueft in BEIDE Richtungen: Ein neuer
     * Einstellwert ohne Zeile ist rot, und eine Zeile, die nachgetragen wurde, muss hier
     * heraus.
     */
    private static final Set<String> OHNE_NEULADEZEILE = Set.of(
            // Die SPEZIALWERKZEUGE [J5a] gelten wie der Schmied nur beim Start - die
            // Berichtszeile des Lesers sagt es.
            "Werkzeugwerte.PFAD_AN", "Werkzeugwerte.PFAD_ERSATZ", "Werkzeugwerte.PFAD_ARTEN",
            "Werkzeugwerte.PFAD_RUTE",
            // F5: Laterne, Vermesserstab, Sammelbeutel - ebenso nur beim Start.
            "Werkzeugwerte.PFAD_LATERNE", "Werkzeugwerte.PFAD_VERMESSERSTAB",
            "Werkzeugwerte.PFAD_SAMMELBEUTEL",
            // Das BLOCKBUCH ist kein Bestandteil der Wirtschaftswerte - es hat seine
            // eigenen Werte und wird beim Start in seine Wache gegeben.
            "Blockbuchwerte.PFAD_BENUTZBAR",
            "Blockbuchwerte.PFAD_FRIST", "Blockbuchwerte.PFAD_HAPPEN",
            "Blockbuchwerte.PFAD_REICHWEITE", "Blockbuchwerte.PFAD_TATEN",
            "Blockbuchwerte.PFAD_WELTEN", "Blockbuchwerte.PFAD_ZEILEN",
            // Die GRENZEN DES RUECKWEGS stehen daneben und werden mit demselben
            // Leser geholt - also auch nur beim Start. Sie gehoeren hierher aus
            // genau demselben Grund, und die Berichtszeile des Lesers sagt den
            // Neustart ausdruecklich.
            "Rueckweggrenzen.PFAD_RADIUS", "Rueckweggrenzen.PFAD_MINUTEN",
            "Rueckweggrenzen.PFAD_BLOECKE",
            // Die STELLEN der Freien Truhen sind kein Wert, sondern eine Liste von
            // Orten: Sie werden beim Start gelesen und in die Wache gegeben.
            "Truhenverzeichnis.PFAD_TRUHEN",
            // Die BERUFSLISTE steckt in der Befehlsvervollstaendigung und wird darum nur
            // beim Start gelesen; der Leser gibt dafuer ausdruecklich keinen Bericht.
            "Berufswerte.PFAD_LISTE",
            // Die WURZEL der Sprungbestaetigung ist kein Wert, sondern der Ort, an dem
            // Bestaetigungen stehen.
            "Wirtschaftswerte.PFAD_BESTAETIGT",
            // Die zwei Unterschluessel einer ERZZEILE stehen in der Tabelle, und die
            // wird als Ganzes verglichen (Erzwerte.PFAD_TABELLE, nenneTabelle): Eine
            // geaenderte Zeile faellt dort auf, weil Erzzeile ein record ist und equals
            // beide Zahlen vergleicht. Eine eigene Zeile je Erz waere eine Wand.
            "Erzwerte.SCHLUESSEL_GEWICHT", "Erzwerte.SCHLUESSEL_AB_STUFE",
            // Der Unterabschnitt der KOSMETIK ist kein Wert, sondern der Ort, an dem ihre
            // Werte stehen - wie die Wurzel der Sprungbestaetigung.
            "Kosmetikwerte.PFAD_KOSMETIK",
            // Die Schluessel eines MERKMALS stehen zusammen in EINER Zeile: Das Merkmal
            // wird als Ganzes verglichen (Kosmetikposten.Merkmal.text, nenneWort), und
            // eine geaenderte Farbe faellt dort auf - wie die Unterschluessel einer
            // Erzzeile. Eine Zeile je Schluessel waere eine Wand.
            "Kosmetikwerte.SCHLUESSEL_FARBE", "Kosmetikwerte.SCHLUESSEL_PARTIKEL",
            "Kosmetikwerte.SCHLUESSEL_FORM", "Kosmetikwerte.SCHLUESSEL_FEUERWERKSFARBEN",
            "Kosmetikwerte.SCHLUESSEL_VERBLASSEN", "Kosmetikwerte.SCHLUESSEL_FUNKELN",
            "Kosmetikwerte.SCHLUESSEL_SCHWEIF", "Kosmetikwerte.SCHLUESSEL_GRUND",
            // [R49 A] Die Postengrenze ist kein eigener Wert der Kosmetik: Sie schneidet die
            // Postenliste beim Lesen ab, und eine geaenderte Liste nennt deren Zeile.
            "Kosmetikwerte.PFAD_HOECHSTENS_POSTEN",
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // [C15] das Tier des Haustiers - in derselben Merkmalszeile.
            "Kosmetikwerte.SCHLUESSEL_TIER",
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            "Kosmetikwerte.SCHLUESSEL_ZEICHEN");

    @Test
    @DisplayName("31cw - jeder Einstellwert des Kerns wird beim Neuladen GENANNT")
    void jederEinstellwertWirdGenannt() {
        // PFAD_ UND SCHLUESSEL_ - geweitet am 20.11.2026, Befund der Pruefrunde: Ein
        // Listenwert hat seinen Pfad (muenzhaus.katalog) und darunter je Eintrag
        // UNTERSCHLUESSEL (gegenstaende, preis, bedingungen). Die heissen SCHLUESSEL_*,
        // standen darum ausserhalb dieser Tafel - und fuer drei von ihnen war das
        // Fehlerbild, gegen das die Tafel gebaut ist, genau hier schon da: Wer
        // rang.leiter.buerger.zahlen oder muenzhaus.katalog.blumenkiste.bedingungen
        // aenderte, las "nichts geaendert", und der neue Wert galt.
        var muster = java.util.regex.Pattern
                .compile("public static final String ((?:PFAD|SCHLUESSEL)_[A-Z_]+)\\s*=");
        String stand = null;
        var alle = new TreeSet<String>();
        for (var datei : Quellen.alleDateien()) {
            String name = datei.getFileName().toString();
            if (!name.endsWith(".java")) {
                continue;
            }
            String klasse = name.substring(0, name.length() - ".java".length());
            String text = Quellen.mitKommentaren(datei);
            if (klasse.equals("Wirtschaftsstand")) {
                // OHNE KOMMENTARE, und das ist ein eigener Befund vom 20.11.2026: Mit
                // ihnen genuegte die Zeile "// Muenzwerte.PFAD_AN bleibt absichtlich
                // ungenannt", um gruen zu sein - ohne eine einzige Berichtszeile. Genau
                // dieser Fehler ist in diesem Projekt schon gemessen worden und der
                // Grund, warum es Quellen.text ueberhaupt gibt (siehe dort:
                // "jederSchluesselWirdGesendet nahm eine Nennung im Javadoc als
                // Benutzung").
                stand = Quellen.text(datei);
            }
            var suche = muster.matcher(text);
            while (suche.find()) {
                alle.add(klasse + "." + suche.group(1));
            }
        }
        assertTrue(stand != null, "Wirtschaftsstand.java nicht gefunden");
        assertTrue(alle.size() > 80, "nur " + alle.size() + " Einstellpfade gefunden -"
                + " die Suche laeuft leer, und dann ist diese Tafel blind");

        var ohneZeile = new TreeSet<String>();
        for (String pfad : alle) {
            if (!stand.contains(pfad)) {
                ohneZeile.add(pfad);
            }
        }

        assertEquals(new TreeSet<>(OHNE_NEULADEZEILE), ohneZeile,
                "Ein Einstellwert ohne Zeile in uebernimm wechselt beim Neuladen STUMM:"
                        + " Er gilt, und der Befehl sagt \"nichts geaendert\". Wer einen"
                        + " neuen Wert anlegt, traegt seine Zeile nach - und wer eine"
                        + " nachgetragen hat, nimmt ihn aus OHNE_NEULADEZEILE heraus.");
    }

    @Test
    @DisplayName("31cz - jeder Weltname der Leser steht in der Liste der nicht"
            + " neuladbaren")
    void jederWeltnameStehtInDerListe() {
        // FUND VOM 20.11.2026: Die vier Weltnamen sind nicht neuladbar - die laufenden
        // Namen werden ausschliesslich beim Start zugewiesen -, standen aber in keiner
        // Liste. Fuer eine fehlende Zeile schrieb der Leser darum "es gilt wolkenwerder",
        // eine Geltung, die erst der naechste Start herstellt.
        //
        // Die Pfadkonstanten sind PAKETPRIVAT und liegen je bei ihrem Leser: Ein Weltname
        // ist kein Wirtschaftswert, der Kern kennt ihn nicht. Diese Tafel ist damit die
        // einzige Stelle, die beide Seiten gegeneinander haelt - 31cw sieht sie nicht,
        // denn ihr Muster verlangt public.
        var muster = Pattern.compile(
                "static final String PFAD_WELT\\s*=\\s*\"([a-z][a-z.]*)\"");
        var gefunden = new TreeSet<String>();
        for (var datei : Quellen.alleDateien()) {
            if (!datei.getFileName().toString().endsWith(".java")) {
                continue;
            }
            var suche = muster.matcher(Quellen.text(datei));
            while (suche.find()) {
                gefunden.add(suche.group(1));
            }
        }
        assertTrue(gefunden.size() > 2,
                "nur " + gefunden.size() + " Weltschluessel gefunden - dann laeuft die"
                        + " Suche leer und diese Tafel ist blind: " + gefunden);

        assertEquals(gefunden, new TreeSet<>(Wirtschaftsliste.NUR_BEIM_START_WELTEN),
                "Links die Weltnamen, die ein Leser aus der Datei holt, rechts die Liste,"
                        + " die fehltText und die Sammelzeile fragen. Fehlt einer rechts,"
                        + " behauptet der Bericht fuer ihn eine Geltung, die ein"
                        + " Neuladen nicht herstellt; steht einer rechts zu viel,"
                        + " verschweigt der Bericht eine Geltung, die stimmt.");
    }

    @Test
    @DisplayName("31da - jeder nicht neuladbare Schluessel traegt den Vermerk DIREKT"
            + " ueber sich")
    void nichtNeuladbarerSchluesselTraegtDenVermerk() {
        // FUND VOM 20.11.2026: laeden.welt war der einzige der vier Weltnamen ohne den
        // Vermerk - nicht, weil er fehlte, sondern weil er VERWAIST war. Der Kopfblock der
        // Markthalle stand ohne Leerzeile direkt ueber "freistaedte:", und damit gehoerte
        // er in YAML den Freistaedten. Das ist die YAML-Fassung der Falle, die 31ak fuer
        // Javadoc haelt: Dort reisst ein eingeschobenes Feld die Doku des Nachbarn ab,
        // hier verschiebt ein umgezogener Abschnitt die Doku zum Nachbarn.
        //
        // Geprueft wird der Kommentarblock DIREKT ueber dem Schluessel. Ein Vermerk
        // irgendwo in der Datei genuegt ausdruecklich nicht: Der Betreiber liest die
        // Zeilen ueber seiner Zeile, und sonst keine.
        String[] zeilen = ausgelieferte("config.yml").split("\n", -1);
        var zuZeile = new java.util.LinkedHashMap<String, Integer>();
        var namen = new java.util.ArrayList<String>();
        var tiefen = new java.util.ArrayList<Integer>();
        for (int i = 0; i < zeilen.length; i++) {
            String ohne = zeilen[i].stripLeading();
            if (ohne.isEmpty() || ohne.startsWith("#") || ohne.startsWith("- ")) {
                continue;
            }
            int doppel = ohne.indexOf(':');
            if (doppel <= 0) {
                continue;
            }
            String name = ohne.substring(0, doppel);
            if (name.contains(" ") || name.contains("\"")) {
                continue;
            }
            int tiefe = zeilen[i].length() - ohne.length();
            while (!tiefen.isEmpty() && tiefen.get(tiefen.size() - 1) >= tiefe) {
                tiefen.remove(tiefen.size() - 1);
                namen.remove(namen.size() - 1);
            }
            namen.add(name);
            tiefen.add(tiefe);
            zuZeile.put(String.join(".", namen), i);
        }
        assertTrue(zuZeile.size() > 200,
                "nur " + zuZeile.size() + " Schluessel in der ausgelieferten config.yml"
                        + " gefunden - dann liest diese Tafel die Datei nicht richtig");

        var ohneVermerk = new TreeSet<String>();
        var nichtNeuladbar = new java.util.ArrayList<String>(
                Wirtschaftsstand.NUR_BEIM_START);
        nichtNeuladbar.addAll(Wirtschaftsliste.NUR_BEIM_START_WELTEN);
        for (String pfad : nichtNeuladbar) {
            Integer zeile = zuZeile.get(pfad);
            assertTrue(zeile != null, pfad + " steht nicht in der ausgelieferten"
                    + " config.yml - dann ist er fuer den Betreiber unsichtbar");
            var block = new StringBuilder();
            for (int i = zeile - 1; i >= 0; i--) {
                String ohne = zeilen[i].stripLeading();
                if (!ohne.startsWith("#")) {
                    break;
                }
                block.append(ohne).append('\n');
            }
            if (!block.toString().contains("NUR BEIM START GELESEN")) {
                ohneVermerk.add(pfad);
            }
        }

        assertEquals(new TreeSet<String>(), ohneVermerk,
                "Diese Schluessel uebernimmt ein Neuladen nicht, und der Kommentarblock"
                        + " direkt ueber ihnen sagt es nicht. Wer sie im Betrieb aendert,"
                        + " liest \"uebernommen\" und bekommt den alten Wert: "
                        + ohneVermerk);
    }

    @Test
    @DisplayName("31cx - die Platzrechnung fragt nach GESTALT und nach GEGENSTAND")
    void platzrechnungFragtGestaltUndGegenstand() {
        // ZWEI BEFUNDE DER PRUEFRUNDE ZU TEIL G (20.11.2026), und beide haben dieselbe
        // Wurzel: Die Rechnung vor der Zahlung war OPTIMISTISCHER als Bukkits addItem.
        // Was sie zu viel verspricht, kostet echte Goldmark - abgebucht, halb geliefert,
        // der ganze Preis erstattet, und das Gelieferte bleibt beim Spieler.
        //
        // 1. DIE GESTALT. addItem fuellt angefangene Stapel nur bei AEHNLICHKEIT auf
        //    (firstPartial fragt isSimilar); die Rechnung verglich nur die ART. Ein im
        //    Amboss umbenannter Stapel war fuer sie ein Aufstockziel und fuer Bukkit
        //    keines.
        // 2. DER GEGENSTAND. "potatoes" ist der Feldblock, "potato" der Gegenstand. Der
        //    Leser der config.yml kann das nicht fragen - isItem wirft ohne Server -,
        //    also faellt die Frage an dieser Naht.
        //
        // Beides ist eine Quelltextzusage, weil Vorratshand einen laufenden Server
        // braucht: Die RECHNUNG selbst prueft VorratshandTest, aber was aus Bukkit
        // hereingeholt wird, sieht nur diese Tafel.
        String hand = Quellen.text(Quellen.alleDateien().stream()
                .filter(datei -> datei.getFileName().toString().equals("Vorratshand.java"))
                .findFirst().orElseThrow());

        assertTrue(hand.contains("aufstockbar[platz] = !plaetze[platz].hasItemMeta();"),
                "die Platzrechnung merkt sich nicht, welcher Stapel eine eigene Gestalt"
                        + " hat - dann rechnet sie einen umbenannten Stapel voll, in den"
                        + " addItem nichts legt");
        assertTrue(hand.contains("art == null || !art.isItem()"),
                "die Naht laesst ein reines BLOCKmaterial durch - ein Posten darauf"
                        + " bucht ab und liefert nichts");
    }

    @Test
    @DisplayName("31eb - die drei Ereigniszweige der Strafwache sind verdrahtet")
    void strafwacheIstVerdrahtet() {
        // DIE GESTALT, GEGEN DIE DIESE TAFEL GEBAUT IST [25.11.2026, Teil B]: Die drei
        // Entscheidungen der Strafwache stehen in eigenen Methoden. Ohne laufenden
        // Server NICHT baubar ist nur AsyncPlayerPreLoginEvent (braucht
        // Server.createProfile) - fuer die Tuer ist diese Tafel die einzige Wache gegen
        // einen Ereigniszweig, der stumm leer wird.
        //
        // RICHTIGGESTELLT [11.12.2026]: Hier stand, auch PlayerCommandPreprocessEvent
        // sei unbaubar. Das gilt nur fuer die zweistellige Form (Player.getServer); die
        // dreistellige mit eigener Empfaengermenge geht, und AsyncChatEvent ebenso.
        // StrafwacheTest 37c-1 bis 37c-5 schicken echte Ereignisse durch Befehl- und
        // Chatzweig. Die Tafel bleibt trotzdem fuer alle drei: Sie kostet nichts und
        // haelt zusaetzlich Prioritaet und Eingriff fest.
        //
        // Dasselbe Fehlerbild wie bei 31an, 31au, 31cr, 31de, 31dp und 31ea: eine
        // gebaute, gruen gepruefte Regel ohne Anschluss. Hier waere die Folge, dass
        // jeder gebannte Spieler hereinkommt und jeder Stummgeschaltete weiterschreibt.
        String wache = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("Strafwache.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Strafwache.java fehlt")));

        // Je Ereignis: der Zuhoerer UND der Aufruf seiner Entscheidung.
        for (String[] paar : new String[][] {
                {"AsyncPlayerPreLoginEvent ereignis", "abweisungFuer("},
                {"AsyncChatEvent ereignis", "absageFuerChat("},
                {"PlayerCommandPreprocessEvent ereignis", "absageFuerBefehl("}}) {
            assertTrue(wache.contains(paar[0]),
                    "der Zuhoerer fuer " + paar[0] + " fehlt - dann wirkt diese"
                            + " Strafart nicht");
            assertTrue(wache.contains(paar[1]),
                    paar[1] + " wird nicht gerufen - die Entscheidung ist gebaut und"
                            + " gruen geprueft, und der Zweig tut nichts");
        }

        // UND SIE GREIFEN EIN: Ein Zuhoerer ohne disallow beziehungsweise
        // setCancelled liest die Strafe nachweislich und laesst den Spieler trotzdem
        // durch - das ist die Gestalt, die eine Methodenprobe niemals sieht.
        assertTrue(wache.contains("ereignis.disallow("),
                "die Tuer weist nicht ab");
        assertEquals(2, wache.split("ereignis.setCancelled\\(true\\)", -1).length - 1,
                "Chat und Befehl brechen ab - genau zweimal setCancelled(true)");

        // UND SIE HOEREN FRUEH GENUG: Auf MONITOR ist die Zeile schon unterwegs, und
        // disallow wirkt dort nicht mehr. Dieselbe Falle, aus der anderen Richtung als
        // bei der Meldewache - jene MUSS auf MONITOR hoeren, weil sie nur ausliefert.
        assertFalse(wache.contains("EventPriority.MONITOR"),
                "eine Wache, die abbricht, darf nicht auf MONITOR hoeren - dort ist"
                        + " nichts mehr zu verhindern");
    }

    @Test
    @DisplayName("31ec - die Ruecksetz-Erinnerung fragt den SCHALTER, nicht einen Weltnamen")
    void ruecksetzErinnerungFragtDenSchalter() {
        // DER FEHLER, GEGEN DEN DIESE TAFEL GEBAUT IST [gefunden 26.11.2026]: Die
        // Warnung bei veralteten Chunks nannte "Kornmark" als festes Wort. Am
        // 25.11.2026 kam die Vogtei dazu - dieselbe Gattung, derselbe Reset - und fiel
        // still durch: Der Betreiber las "Fuer Kornmark ist das Zuruecksetzen faellig"
        // und setzte die Vogtei nicht zurueck.
        //
        // Das ist mehr als eine vergessene Erinnerung. Bei der Vogtei ist der Reset die
        // BEGRUENDUNG dafuer, dass eine ablaufende Mitgliedschaft harmlos ist
        // (Plan 8.5): Dort bleibt kein Gebautes, WEIL zurueckgesetzt wird. Eine
        // Erinnerung, die sie nicht nennt, nimmt dieser Begruendung die Grundlage.
        //
        // Dieselbe Bauart wie 31eb: Die Wirkung ist eine Protokollzeile, und die sieht
        // keine Probe. Was pruefbar bleibt, ist der ANSCHLUSS.
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));
        // ZWEI FENSTER, und das ist nicht Umstand, sondern gemessen [26.11.2026]:
        // Die erste Fassung dieser Tafel suchte den Weltnamen MIT Anfuehrungszeichen
        // ("\"" + welt + "\""). Im Quelltext stehen die aber maskiert - aus
        // \"Kornmark\" wird Backslash-Anfuehrung-K..., und davor steht eben KEINE
        // nackte Anfuehrung. Eine Einspritzung, die genau diesen Fehler wieder
        // einbaute, lief an der Tafel vorbei. Jetzt wird der nackte Name gesucht -
        // und darum muss das Fenster die Kommentare AUSSCHLIESSEN, denn die
        // Begruendung oben nennt Kornmark und Vogtei zu Recht.
        int warnung = plugin.indexOf("getLogger().warning(\"Veraltete Chunks: \"");
        assertTrue(warnung > 0, "die Warnung ueber veraltete Chunks gibt es nicht mehr -"
                + " dann erfaehrt niemand von einem Versionswechsel");

        // Fenster 1: NUR die Argumente der Warnung - dort steht kein Kommentar.
        String argumente = plugin.substring(warnung,
                Math.min(plugin.length(), warnung + 900));
        for (String welt : new String[] {"Kornmark", "kornmark", "Vogtei", "vogtei"}) {
            assertTrue(!argumente.contains(welt),
                    "der Weltname " + welt + " steht im Text der Warnung - genau das"
                            + " war der Fehler vom 26.11.2026: die Vogtei fiel durch"
                            + " eine Zeile, die nur Kornmark nannte, still durch");
        }

        // Fenster 2: was VOR der Warnung steht - dort wird der Schalter gefragt.
        String davor = plugin.substring(Math.max(0, warnung - 800), warnung);
        assertTrue(davor.contains("resetJeVersion()"),
                "die Warnung fragt den Schalter nicht - dann haengt sie wieder an"
                        + " einem festen Weltnamen, und die naechste Farmwelt faellt"
                        + " still durch");
    }

    @Test
    @DisplayName("31ed - jede Tat des Blockbuchs ist in der config.yml angeschlossen")
    void jedeTatIstAngeschlossen() {
        // DER FEHLER, GEGEN DEN DIESE TAFEL GEBAUT IST [gefunden 26.11.2026, beim
        // Bauen des Rueckwegs]: Blocktat.SPRENGEN war angelegt, ihr Wort in der
        // Sprachdatei, zwei Zuhoerer gebaut, ihre Haken in BlockwacheTest gezaehlt,
        // der Rueckrollplan konnte Sprengungen zuruecknehmen - und das Blockbuch
        // schrieb sie NICHT. Die Tat stand weder in Blockbuchwerte.VORGABE_AUSWAHL
        // noch irgendwo in der ausgelieferten config.yml, und die Wache fragt vor
        // jeder Zeile werte.schreibt(...).
        //
        // Nichts bricht, nichts wird rot. Ein TNT-Grief landet in keiner Zeile, und
        // der Rueckweg ist fuer genau den Fall wirkungslos, fuer den er gebaut
        // wurde - das faellt erst dem Betreiber auf, der einen Krater vor sich hat.
        //
        // GEPRUEFT WIRD DER ANSCHLUSS und nicht die Vorgabe: Eine Tat darf in der
        // Vorgabe fehlen, wenn eine WELT sie nennt - genau so steht benutzen da, und
        // zwar mit Begruendung (es ist die haeufigste Tat und fuellt die Tabelle mit
        // Tueroeffnungen). Was NICHT sein darf, ist eine Tat, die nirgends steht:
        // Die gibt es dann im Programm, in der Sprachdatei und in der Wache, und
        // wirkt nie.
        String datei = ausgelieferte("config.yml");
        int anfang = datei.indexOf("blockbuch:");
        assertTrue(anfang >= 0, "der Abschnitt blockbuch: muss in der ausgelieferten"
                + " config.yml stehen");

        // Gelesen werden die LISTEN und nicht der ganze Abschnitt: Ein Tatname in
        // einem Kommentar waere sonst ein Anschluss, und genau das war er nicht -
        // "sprengen" stand am 26.11.2026 in mehreren Kommentaren dieser Datei.
        var listen = new java.util.ArrayList<String>();
        for (String zeile : datei.substring(anfang).split("\n", -1)) {
            String nackt = zeile.strip();
            if (nackt.startsWith("#")) {
                continue;
            }
            int klammer = nackt.indexOf('[');
            if (klammer >= 0 && nackt.endsWith("]")) {
                listen.add(nackt.substring(klammer + 1, nackt.length() - 1));
            }
            // Der Abschnitt endet an der ersten Zeile ohne Einrueckung - sonst
            // zaehlten die Listen JEDES folgenden Abschnitts mit, und die Tafel
            // waere gruen, weil irgendwo irgendeine Liste ein Wort trifft.
            if (!zeile.isBlank() && !zeile.startsWith(" ")
                    && !zeile.startsWith("blockbuch:")) {
                break;
            }
        }
        assertTrue(listen.size() >= 3,
                "nur " + listen.size() + " Listen im Abschnitt blockbuch: gelesen -"
                        + " dann prueft diese Tafel fast nichts: " + listen);

        var fehlen = new java.util.ArrayList<String>();
        for (Blocktat tat : Blocktat.values()) {
            boolean inDerVorgabe = Blockbuchwerte.VORGABE_AUSWAHL.taten()
                    .contains(tat);
            boolean inEinerListe = listen.stream().anyMatch(liste ->
                    java.util.Arrays.stream(liste.split(","))
                            .map(String::strip)
                            .anyMatch(wort -> wort.equals(tat.schluessel())));
            if (!inDerVorgabe && !inEinerListe) {
                fehlen.add(tat.schluessel());
            }
        }
        assertEquals(java.util.List.of(), fehlen,
                "Diese Taten gibt es im Programm, in der Sprachdatei und in der Wache -"
                        + " und sie wirken NIE: Sie stehen weder in"
                        + " Blockbuchwerte.VORGABE_AUSWAHL noch in einer Liste des"
                        + " Abschnitts blockbuch: der ausgelieferten config.yml. Wer eine"
                        + " neue Tat baut, traegt sie in die Vorgabe ein (wenn sie"
                        + " ueberall gelten soll) oder bei der Welt, in der ihre Frage"
                        + " gestellt wird. Ein Kommentar zaehlt nicht: Diese Tafel liest"
                        + " nur die Listen.");
    }

    @Test
    @DisplayName("31ee - die Weltvorschlaege des Rueckwegs sind KURZ wie die Befehlszeile")
    void weltvorschlaegeSindKurz() {
        // DER FALL, DER GEGEN KEINE PROBE LIEF [Einspritzung V, 26.11.2026]: Die
        // Vorschlagsliste steht in Rueckrollung.ueberBukkit, also hinter einem
        // Aufruf, den ohne laufenden Server keine Probe erreicht - gemessen gegen
        // ALLE Paper-Proben, und sie blieben gruen.
        //
        // Was dabei kaputtgeht: Brigadiers word() kennt keinen Doppelpunkt. Gaebe
        // die Liste "freimarken:altfurt" vor, waere jeder Vorschlag unbrauchbar,
        // und die Absage bei unbekannter Welt naennte Namen, die der Befehl nicht
        // annimmt. Die Bestaetigungszeile kuerzt dagegen (Blocktext.bestaetigung,
        // durch Einspritzung S gedeckt) - zwei Stellen, die verschiedene Formen
        // nennen, und eine gibt vor, was die andere ablehnt.
        //
        // Geprueft wird ZEILENWEISE und der Treffer ist die ZEILE: Eine Zaehltafel
        // liesse sich hochdrehen, und bei einer zweiten Vorschlagsliste waere sie
        // blind.
        String quelle = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("Rueckrollung.java"))
                .findFirst().orElseThrow(() -> new AssertionError(
                        "Rueckrollung.java nicht gefunden")));
        int gepruefte = 0;
        for (String zeile : quelle.split("\n", -1)) {
            if (!zeile.contains("namen.add(")) {
                continue;
            }
            gepruefte++;
            assertTrue(zeile.contains("Blocktext.kurzeWelt("),
                    "Diese Zeile legt einen Weltnamen in die Vorschlagsliste, ohne"
                            + " ihn zu kuerzen: " + zeile.strip()
                            + " -- Brigadiers word() kennt keinen Doppelpunkt, also"
                            + " waere jeder Vorschlag mit Namensraum unbrauchbar, und"
                            + " die Absage bei unbekannter Welt naennte Namen, die der"
                            + " Befehl nicht annimmt. Blocktext.bestaetigung kuerzt;"
                            + " beide Stellen muessen dieselbe Form nennen.");
        }
        assertEquals(1, gepruefte,
                "erwartet wird GENAU EINE Zeile, die einen Weltnamen in die Liste"
                        + " legt. Keine heisst, dass diese Tafel ihren Gegenstand nicht"
                        + " mehr findet - dann prueft sie nichts. Mehr heisst, dass eine"
                        + " zweite Liste dazugekommen ist; die gehoert hier mitgezaehlt.");
    }

    @Test
    @DisplayName("31ef - jede Wache, die Listener umsetzt, ist auch ANGEMELDET")
    void jedeWacheIstAngemeldet() {
        // DIE REGEL AN EINER STELLE. Bisher hatte jede Wache ihre eigene
        // handgeschriebene Zeile - 31an (Truhenwache), 31au, 31cr (Rangwache),
        // 31de (Menuewache) und die Erzwache: fuenfmal dieselbe Fehlergestalt,
        // fuenfmal eine neue Zeile hinterher. Eine Wache, die niemand von Hand
        // eintraegt, ist damit stumm nicht angemeldet.
        //
        // 31cs haelt die Stufe darunter (jeder Empfaenger traegt @EventHandler),
        // und zusammen schliessen die zwei die Luecke: gebaut, markiert UND
        // verdrahtet. Eine Wache, die alle drei Stufen besteht, kann noch das
        // Falsche tun - aber sie wird gerufen.
        //
        // Anerkannt werden die zwei Formen, die das Plugin benutzt:
        // registerEvents(new Wache(...)) und registerEvents(wache, this) mit einer
        // Oertlichen, die genauso heisst wie ihre Klasse, nur klein. Eine dritte
        // Form macht diese Tafel ROT und nicht stumm gruen - das ist die richtige
        // Richtung: Dann sieht ein Mensch nach, ob die Wache wirklich dranhaengt.
        String plugin = plugintext();
        var ohneAnmeldung = new java.util.TreeSet<String>();
        var gefundene = new java.util.TreeSet<String>();
        for (Path datei : Quellen.alle()) {
            String text = Quellen.text(datei);
            String name = datei.getFileName().toString().replace(".java", "");
            if (!text.contains("implements Listener")
                    || name.equals("FreimarkenPlugin")) {
                continue;
            }
            gefundene.add(name);
            String klein = name.substring(0, 1).toLowerCase(java.util.Locale.ROOT)
                    + name.substring(1);
            // IM ARGUMENT VON registerEvents UND NICHT IRGENDWO: Ein blankes
            // "new Wache(" galt vorher als Nachweis - damit kaeme eine Wache
            // durch, die irgendwo gebaut und nie angemeldet wird, also genau
            // die Fehlergestalt, die diese Tafel fangen soll. Gesucht wird
            // darum je registerEvents( im Aufruf selbst, bis zu SEINER
            // schliessenden Klammer.
            //
            // [K5, 02.12.2026] Vorher war das ein Fenster von 400 Zeichen bis zum
            // ersten ", this)" - und das lief ueber den Aufruf hinaus, sobald
            // dessen "this" auf der naechsten Zeile stand. Die Gegenprobe V10 nahm
            // die Anmeldung der Chatwache heraus und liess nur ihr "new" stehen:
            // Das Fenster der Zeile davor (Kosmetikwache, ", this" umgebrochen)
            // reichte bis dorthin, und diese Tafel blieb gruen.
            boolean angemeldet = false;
            int stelle = plugin.indexOf("registerEvents(");
            while (stelle >= 0 && !angemeldet) {
                int anfang = stelle + "registerEvents(".length();
                String aufruf = argumenttext(plugin, anfang, false);
                String argument = argumenttext(plugin, anfang, true);
                angemeldet = aufruf.contains("new " + name + "(")
                        || argument.equals(klein);
                stelle = plugin.indexOf("registerEvents(", stelle + 1);
            }
            if (angemeldet) {
                continue;
            }
            ohneAnmeldung.add(name);
        }

        // ERST DIE ZAHL DER FUNDE, dieselbe Begruendung wie bei 31cs: Ein Suchmuster,
        // das nichts mehr trifft, ist eine Tafel, die gruen ist, ohne etwas geprueft
        // zu haben. Untergrenze und keine Gleichheit - jede neue Wache darf sie
        // erhoehen.
        assertTrue(gefundene.size() >= 29,
                "nur " + gefundene.size() + " Wachen gefunden (" + gefundene
                        + ") - es waren 29 am 26.11.2026. Das Muster passt offenbar"
                        + " nicht mehr auf den Quelltext, und eine Tafel, die nur einen"
                        + " Teil sieht, ist schlimmer als keine.");

        assertEquals(java.util.Set.of(), ohneAnmeldung,
                "Diese Klassen setzen Listener um, werden aber in FreimarkenPlugin"
                        + " nirgends angemeldet. Sie sind gebaut, haben @EventHandler"
                        + " und werden NIE gerufen - Bukkit meldet dazu nichts, denn"
                        + " eine nicht angemeldete Klasse ist keine Wache, sondern"
                        + " Quelltext. Erkannt werden new <Name>( und registerEvents("
                        + "<name>,  - wird eine Wache auf einem dritten Weg angemeldet,"
                        + " gehoert dieser Weg hier hinein: " + ohneAnmeldung);
    }

    @Test
    @DisplayName("31el - die Namenswache hoert auf den Anmeldeversuch, und der Start traegt nach")
    void namenswacheIstVerdrahtet() {
        // DREI ANSCHLUESSE, DIE KEINE PROBE ERREICHT [28.11.2026, Bannliste]: Ein
        // Gebannter tritt nie bei, also schreibt der Beitritt seinen Namen nie. Darum
        // gibt es zwei weitere Wege - und beide haengen an Stellen, die ohne Server
        // nicht zu betreten sind: AsyncPlayerPreLoginEvent laesst sich nicht bauen
        // (Server.createProfile), und onEnable laeuft in keiner Probe.
        // NamenswacheTest prueft nachAnmeldeversuch und trageNach - und genau darum
        // koennten der Zweig und der Startaufruf stumm leer werden, und die Bannliste
        // zeigte wieder Kennungen statt Namen. Dieselbe Gestalt wie 31eb.
        String wache = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("Namenswache.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Namenswache.java fehlt")))
                .replaceAll("\\s+", " ");
        String kopf = "public void beimAnmeldeversuch(AsyncPlayerPreLoginEvent ereignis) {";
        int zweig = wache.indexOf(kopf);
        assertTrue(zweig > 0, "der Zuhoerer fuer den Anmeldeversuch fehlt - dann steht"
                + " ein umbenannter Gebannter fuer immer unter dem alten Namen da");
        // Der Rumpf bis zur schliessenden Klammer: Er enthaelt keine weitere.
        String rumpf = wache.substring(zweig + kopf.length(), wache.indexOf("}", zweig));
        assertTrue(rumpf.contains("nachAnmeldeversuch(ereignis.getLoginResult(),"
                        + " ereignis.getUniqueId(), ereignis.getName());"),
                "der Zweig ruft die Entscheidung nicht (oder nicht mit dem ERGEBNIS der"
                        + " Tuer): " + rumpf.strip());
        // MONITOR: Erst dort steht fest, ob die Strafwache (NORMAL) abgewiesen hat.
        // Frueher gefragt, saehe der Zweig jeden Gebannten als zugelassen.
        String davor = wache.substring(Math.max(0, zweig - 80), zweig);
        assertTrue(davor.contains("@EventHandler(priority = EventPriority.MONITOR)"),
                "der Anmeldeversuch muss auf MONITOR hoeren: " + davor.strip());

        String plugin = plugintext().replaceAll("\\s+", " ");
        int bau = plugin.indexOf("new Namenswache(");
        assertTrue(bau > 0, "die Namenswache wird nicht gebaut");
        String bauaufruf = plugin.substring(bau, plugin.indexOf(";", bau));
        // DER WEG IN DEN HAUPTFADEN: Ein Runnable::run hier schriebe im Netzfaden auf
        // die eine Verbindung, mitten in eine offene Transaktion des Hauptfadens.
        assertTrue(bauaufruf.contains("getScheduler().runTask(this, tat)"),
                "die Namenswache bekommt nicht den Scheduler als Weg in den Hauptfaden: "
                        + bauaufruf);
        assertTrue(plugin.contains("namenswache.trageNach(java.util.Arrays.asList("
                        + "getServer().getOfflinePlayers()));"),
                "der Start traegt die Namen nicht nach - dann stehen alle, die seit dem"
                        + " Einspielen nicht mehr da waren, auf der Seite nur als Kennung,"
                        + " allen voran die Altbanne");
    }

    // --- Die Rechtekette: 31eg bis 31ek [27.11.2026] ---------------------------

    /**
     * Der Argumenttext ab der oeffnenden Klammer, bis zur passenden.
     *
     * <p>EINE Stelle fuer alle Tafeln dieser Kette, und das ist nicht
     * Sparsamkeit: Zwei Kopien derselben Lesung koennen auseinanderlaufen, und
     * dann benennen zwei Tafeln denselben Zweig verschieden - ein Mensch, der die
     * eine liest, findet den Eintrag in der anderen nicht.
     *
     * <p>{@code bisKomma} fuer {@code Commands.argument(name, typ)}: Dort ist nur
     * der erste Teil der Name.
     *
     * <p>Leerraum wird vereinheitlicht und die Spur eines Zeilenumbruchs getilgt
     * ({@code ) .hasPermission} wird {@code ).hasPermission}). Sonst macht schon
     * ein anderer Umbruch im Quelltext eine Tafel rot, und eine Tafel, die bei
     * jeder Formatierung rot wird, wird ausgenommen.
     *
     * <p>Nicht privat: {@code BahnE37Test} 37e-5 liest damit die Anmeldungen in
     * {@code registriereBefehle} - dieselbe Lesung wie 31ek, keine zweite.
     */
    static String argumenttext(String text, int anfang, boolean bisKomma) {
        int tiefe = 1;
        int lauf = anfang;
        while (lauf < text.length()) {
            char zeichen = text.charAt(lauf);
            if (zeichen == '(') {
                tiefe++;
            } else if (zeichen == ')') {
                tiefe--;
                if (tiefe == 0) {
                    break;
                }
            } else if (zeichen == ',' && tiefe == 1 && bisKomma) {
                break;
            }
            lauf++;
        }
        return String.join(" ", text.substring(anfang, lauf).trim().split("\\s+"))
                .replace(" .", ".").replace(" )", ")").replace("( ", "(");
    }

    /**
     * Der Name einer Deklaration auf Klassenebene, oder {@code null}.
     *
     * <p>Gebraucht fuer den PFAD eines Knotens: Eine Hilfsmethode, die einen
     * Knoten baut und zurueckgibt ({@code anwesendeNamen()},
     * {@code zusammenlegenZweig()}), hat im Text keinen Vater. Ohne den
     * Methodennamen trugen zwei solche Knoten denselben Pfad - gemessen am
     * 27.11.2026 in drei Klassen -, und zwei gleiche Pfade machen die Tafel
     * unpruefbar.
     */
    private static String istDeklaration(String zeile) {
        String gestrafft = zeile.strip();
        if (!zeile.startsWith("    ") || zeile.startsWith("     ")) {
            return null;
        }
        if (!gestrafft.endsWith("{") || !gestrafft.contains("(")) {
            return null;
        }
        for (String anfang : List.of("}", "//", "*", "@")) {
            if (gestrafft.startsWith(anfang)) {
                return null;
            }
        }
        String vorn = gestrafft.substring(0, gestrafft.indexOf('(')).strip();
        if (vorn.isEmpty()) {
            return null;
        }
        String[] teile = vorn.split("\\s+");
        return teile[teile.length - 1];
    }

    /**
     * Jeder Knoten einer Befehlsdatei mit seinem WEG und seinem Riegel.
     *
     * <p><b>Der Weg und nicht das Wort</b>, und das ist der Fund vom 27.11.2026:
     * Eine Tafel, die nur Knotenwoerter haelt, sieht nicht, wenn ein Unterbaum
     * UMGEHAENGT wird. Haengt jemand das Namensargument samt
     * {@code bestaetigen} von {@code raeumen} an einen offenen Geschwisterzweig,
     * bleibt die Woerterliste dieselbe - und der Weg zur Tat fuehrt ohne Riegel.
     * Ein Pfad aendert sich beim Umhaengen und bleibt beim Umordnen.
     *
     * <p>Der VATER eines Knotens in Klammertiefe D ist der zuletzt geoeffnete
     * Knoten einer KLEINEREN Tiefe - so ist eine Baukette gebaut
     * ({@code .then(Commands.literal(x).then(Commands.literal(y)))}). Hat er
     * keinen, ist er die Wurzel eines Baums, und dann tritt die Methode an seine
     * Stelle.
     *
     * <p>Der RIEGEL in Tiefe D gehoert dem Knoten derselben Tiefe: In der Kette
     * steht {@code .requires(} hinter dem {@code Commands.literal(} desselben
     * Gliedes. Findet sich dort keiner, wird daraus ein Eintrag
     * {@code (KEIN KNOTEN)} - die Tafel wird ROT und nicht stumm falsch.
     *
     * @return je Knoten {@code {Pfad, Riegel}}, Riegel {@code null} wenn keiner
     */
    private static List<String[]> befehlsernte(String text) {
        var knotenJeTiefe = new TreeMap<Integer, String>();
        var nummerJeTiefe = new TreeMap<Integer, Integer>();
        var aus = new ArrayList<String[]>();
        String methode = "?";
        int tiefe = 0;
        boolean zeilenanfang = true;
        for (int stelle = 0; stelle < text.length(); stelle++) {
            if (zeilenanfang) {
                int ende = text.indexOf('\n', stelle);
                String zeile = text.substring(stelle,
                        ende < 0 ? text.length() : ende);
                String name = istDeklaration(zeile);
                if (name != null) {
                    methode = name;
                }
                zeilenanfang = false;
            }
            String marke = null;
            boolean bisKomma = false;
            boolean istKnoten = true;
            if (text.startsWith("Commands.literal(", stelle)) {
                marke = "Commands.literal(";
            } else if (text.startsWith("Commands.argument(", stelle)) {
                marke = "Commands.argument(";
                bisKomma = true;
            } else if (text.startsWith(".requires(", stelle)) {
                marke = ".requires(";
                istKnoten = false;
            }
            if (marke != null) {
                String wort = argumenttext(text, stelle + marke.length(),
                        bisKomma);
                if (istKnoten) {
                    var eltern = knotenJeTiefe.headMap(tiefe);
                    String vater = eltern.isEmpty()
                            ? methode + "()"
                            : eltern.get(eltern.lastKey());
                    String pfad = vater + ">" + wort;
                    knotenJeTiefe.tailMap(tiefe).clear();
                    nummerJeTiefe.tailMap(tiefe).clear();
                    knotenJeTiefe.put(tiefe, pfad);
                    nummerJeTiefe.put(tiefe, aus.size());
                    aus.add(new String[] {pfad, null});
                } else if (nummerJeTiefe.containsKey(tiefe)) {
                    aus.get(nummerJeTiefe.get(tiefe))[1] = wort;
                } else {
                    aus.add(new String[] {"(KEIN KNOTEN)", wort});
                }
            }
            char zeichen = text.charAt(stelle);
            if (zeichen == '(') {
                tiefe++;
            } else if (zeichen == ')') {
                tiefe--;
            } else if (zeichen == '\n') {
                zeilenanfang = true;
            }
        }
        return List.copyOf(aus);
    }

    /**
     * Je Befehlsklasse jeder Weg, den ein Spieler tippen kann.
     *
     * <p><b>Der Fund, der diese Tafel noetig macht:</b> Nimmt man aus
     * {@code FreistadtBefehle} den Block
     * {@code .then(Commands.literal(\"stadtrecht\").executes(this::kaufeStadtrecht))}
     * heraus, bleiben ALLE Proben des Moduls gruen. Der Befehl waere gebaut,
     * geprueft und unsichtbar wirkungslos - ein Spieler bekaeme
     * \"Unknown command\", und keine Probe sagte es. Eine
     * Lesesuche ueber alle 27 Befehlsklassen fand 34 Zweige in derselben Lage.
     *
     * <p><b>Warum der Quelltext und nicht der Baum:</b> Der Baumlauf in
     * {@code FreimarkenBefehlTest} ist die staerkere Form, und /freimarken ist
     * genau darum die einzige Klasse ohne Luecke - sie hat einen Baumlauf UND
     * eine Uebersichtszeile als zweites Artefakt. Beides laesst sich nicht
     * 27-mal nachbauen: Die meisten Befehlsklassen brauchen zum Bauen einen
     * Server. Der Quelltext liegt fuer jede gleich da.
     *
     * <p><b>PFADE und nicht Woerter</b> - die Begruendung steht an
     * {@link #befehlsernte}. Sortiert, damit eine Umordnung gruen bleibt und ein
     * Umhaengen nicht.
     *
     * <p>Ein neuer Zweig macht diese Tafel ROT: Wer einen Befehl dazubaut, traegt
     * ihn hier ein und hat damit entschieden, dass es ihn geben soll.
     *
     * <p>GEERNTET aus dem gruenen Stand vom 27.11.2026, nicht abgeschrieben -
     * von Hand fehlte genau der Zweig, den man gerade nicht sieht.
     */
    private static final Map<String, String> PFADE_JE_BEFEHLSKLASSE =
            Map.ofEntries(
                Map.entry("AnfragenBefehle",
                        "tpaccept()>\"tpaccept\"; "
                                + "tpahere()>befehlsname; "
                                + "tpahere()>befehlsname>\"spieler\"; "
                                + "tpdeny()>\"tpdeny\""),
                Map.entry("BerufeBefehle",
                        "beruf()>ARGUMENT; beruf()>ARGUMENT>\"liste\"; "
                                + "beruf()>ARGUMENT>\"stand\"; "
                                + "beruf()>ARGUMENT>\"verlassen\"; "
                                + "beruf()>ARGUMENT>\"verlassen\">BESTAETIGEN; "
                                + "beruf()>ARGUMENT>\"waehlen\"; "
                                + "beruf()>ARGUMENT>FAEHIGKEIT; "
                                + "beruf()>ARGUMENT>FAEHIGKEIT>FAEHIGKEIT_ARGUMENT; "
                                + "beruf()>ARGUMENT>FAEHIGKEIT>FAEHIGKEIT_ARGUMENT>WAHL_ARGUMENT; "
                                + "beruf()>ARGUMENT>FERTIGKEITEN; "
                                + "beruf()>ARGUMENT>STUFE; "
                                + "beruf()>ARGUMENT>STUFE>KAUFEN; "
                                + "beruf()>ARGUMENT>STUFE>KAUFEN>BESTAETIGEN; "
                                + "berufsargument()>ARGUMENT; "
                                + "fertigkeiten()>FERTIGKEITEN"),
                Map.entry("BlockBefehle",
                        "blockbuch()>\"blockbuch\"; "
                                + "blockbuch()>\"blockbuch\">\"spieler\"; "
                                + "blockbuch()>\"blockbuch\">\"spieler\">\"name\""),
                Map.entry("BundBefehle",
                        "freimarken()>\"freimarken\"; "
                                + "freimarken()>\"freimarken\">\"altfurt\"; "
                                + "freimarken()>\"freimarken\">\"altfurt\">\"sichern"
                                + "\"; "
                                + "freimarken()>\"freimarken\">\"altfurt\">\"sichern"
                                + "\">\"bau\"; "
                                + "freimarken()>\"freimarken\">\"altfurt\">\"sichern"
                                + "\">\"bau\">\"bestaetigen\"; "
                                + "freimarken()>\"freimarken\">\"besitz\"; "
                                + "freimarken()>\"freimarken\">\"besitz\">\"freigebe"
                                + "n\"; "
                                + "freimarken()>\"freimarken\">\"besitz\">\"freigebe"
                                + "n\">\"x\"; "
                                + "freimarken()>\"freimarken\">\"besitz\">\"freigebe"
                                + "n\">\"x\">\"z\"; "
                                + "freimarken()>\"freimarken\">\"besitz\">\"freigebe"
                                + "n\">\"x\">\"z\">\"bestaetigen\"; "
                                + "freimarken()>\"freimarken\">\"besitz\">\"uebertra"
                                + "gen\"; "
                                + "freimarken()>\"freimarken\">\"besitz\">\"uebertra"
                                + "gen\">\"x\"; "
                                + "freimarken()>\"freimarken\">\"besitz\">\"uebertra"
                                + "gen\">\"x\">\"z\"; "
                                + "freimarken()>\"freimarken\">\"besitz\">\"uebertra"
                                + "gen\">\"x\">\"z\">\"spieler\"; "
                                + "freimarken()>\"freimarken\">\"boden\"; "
                                + "freimarken()>\"freimarken\">\"boden\">\"x\"; "
                                + "freimarken()>\"freimarken\">\"boden\">\"x\">\"z\"; "
                                + "freimarken()>\"freimarken\">\"boden\">\"x\">\"z\">"
                                + "\"ok\"; "
                                + "freimarken()>\"freimarken\">\"bugreport\"; "
                                + "freimarken()>\"freimarken\">\"bugreport\">\"nummer\"; "
                                + "freimarken()>\"freimarken\">\"bugreport\">\"nummer\">\"spieler\"; "
                                + "freimarken()>\"freimarken\">\"bugreport\">\"nummer\">\"spieler\">\"nutzlast\"; "
                                + "freimarken()>\"freimarken\">\"farben\"; "
                                + "freimarken()>\"freimarken\">\"figuren\"; "
                                + "freimarken()>\"freimarken\">\"figuren\">\"neu\"; "
                                + "freimarken()>\"freimarken\">\"freischaltung\"; "
                                + "freimarken()>\"freimarken\">\"freischaltung\">\"gold\""
                                + "; "
                                + "freimarken()>\"freimarken\">\"freischaltung\">\"gold\""
                                + ">\"bestellung\"; "
                                + "freimarken()>\"freimarken\">\"freischaltung\">\"gold\""
                                + ">\"bestellung\">\"spieler\"; "
                                + "freimarken()>\"freimarken\">\"freischaltung\">\"gold\""
                                + ">\"bestellung\">\"spieler\">\"goldmark\"; "
                                + "freimarken()>\"freimarken\">\"freischaltung\">\"gutsc"
                                + "hein\"; "
                                + "freimarken()>\"freimarken\">\"freischaltung\">\"gutsc"
                                + "hein\">\"bestellung\"; "
                                + "freimarken()>\"freimarken\">\"freischaltung\">\"gutsc"
                                + "hein\">\"bestellung\">\"hash\"; "
                                + "freimarken()>\"freimarken\">\"freischaltung\">\"gutsc"
                                + "hein\">\"bestellung\">\"hash\">\"goldmark\"; "
                                // [24.12.2026] Die Nachricht zum Shop-Kauf - nur die Konsole.
                                + "freimarken()>\"freimarken\">\"geschenk\"; "
                                + "freimarken()>\"freimarken\">\"geschenk\">\"bestellung\"; "
                                + "freimarken()>\"freimarken\">\"geschenk\">\"bestellung\""
                                + ">\"spieler\"; "
                                + "freimarken()>\"freimarken\">\"geschenk\">\"bestellung\""
                                + ">\"spieler\">\"nutzlast\"; "
                                // [R56 J56] Der Rueckweg der Auskunft - nur die Konsole.
                                + "freimarken()>\"freimarken\">\"ki-antwort\"; "
                                + "freimarken()>\"freimarken\">\"ki-antwort\">\"nummer\"; "
                                + "freimarken()>\"freimarken\">\"ki-antwort\">\"nummer\""
                                + ">\"nutzlast\"; "
                                + "freimarken()>\"freimarken\">\"messstelle\"; "
                                + "freimarken()>\"freimarken\">\"mitglied\"; "
                                + "freimarken()>\"freimarken\">\"mitglied\">\"setze\"; "
                                + "freimarken()>\"freimarken\">\"mitglied\">\"setze\">\"beleg\"; "
                                + "freimarken()>\"freimarken\">\"mitglied\">\"setze\">\"beleg\""
                                + ">\"uuid\"; "
                                + "freimarken()>\"freimarken\">\"mitglied\">\"setze\">\"beleg\""
                                + ">\"uuid\">\"knoten\"; "
                                + "freimarken()>\"freimarken\">\"mitglied\">\"setze\">\"beleg\""
                                + ">\"uuid\">\"knoten\">\"bis\"; "
                                + "freimarken()>\"freimarken\">\"neuladen\"; "
                                + "freimarken()>\"freimarken\">\"parzelle\"; "
                                + "freimarken()>\"freimarken\">\"parzelle\">\"x\"; "
                                + "freimarken()>\"freimarken\">\"parzelle\">\"x\">\"z\""
                                + "; freimarken()>\"freimarken\">\"preis\"; "
                                + "freimarken()>\"freimarken\">\"preis\">\"besessen\""
                                + "; "
                                // R49 Bahn D: der Team-Zweig /freimarken spawner <wesen>.
                                + "freimarken()>\"freimarken\">\"spawner\"; "
                                + "freimarken()>\"freimarken\">\"spawner\">\"wesen\"; "
                                // F28: Vorgaben zeigen und bestaetigen.
                                + "freimarken()>\"freimarken\">\"vorgaben\"; "
                                + "freimarken()>\"freimarken\">\"vorgaben\">\"ok\"; "
                                + "freimarken()>\"freimarken\">\"vorgenerieren\"; "
                                + "freimarken()>\"freimarken\">\"welt\"; "
                                + "freimarken()>waehrung.befehlswort(); "
                                + "freimarken()>waehrung.befehlswort()>\"spieler"
                                + "\"; "
                                + "freimarken()>waehrung.befehlswort()>\"spieler"
                                + "\">\"betrag\"; "
                                // F5: der Team-Zweig der Spezialwerkzeuge.
                                + "werkzeugbaum()>\"werkzeug\"; "
                                + "werkzeugbaum()>wort; "
                                + "werkzeugbaum()>wort>\"spieler\"; "
                                + "werkzeugbaum()>wort>\"spieler\">\"art\""),
                Map.entry("EinsichtBefehle",
                        "einsehen()>ARGUMENT; "
                                + "einsehen()>ARGUMENT>AN; "
                                + "einsehen()>ARGUMENT>AUS"),
                Map.entry("FehlerBefehle",
                        "bugreport()>ARGUMENT; bugreport()>ARGUMENT>\"text\""),
                Map.entry("FreistadtBefehle",
                        "freistadt()>ARGUMENT; "
                                + "freistadt()>ARGUMENT>\"angebote\"; "
                                + "freistadt()>ARGUMENT>\"aufgeben\"; "
                                + "freistadt()>ARGUMENT>\"aufgeben\">\"bestaetigen"
                                + "\"; freistadt()>ARGUMENT>\"ausbau\"; "
                                + "freistadt()>ARGUMENT>\"ausbau\">\"bestaetigen\"; "
                                + "freistadt()>ARGUMENT>\"ausbau\">\"bestaetigen\">ARGUMENT_STUFE; "
                                + "freistadt()>ARGUMENT>\"gebuehr\"; "
                                + "freistadt()>ARGUMENT>\"gebuehr\">ARGUMENT_PROZENT; "
                                + "freistadt()>ARGUMENT>\"gruenden\"; "
                                + "freistadt()>ARGUMENT>\"gruenden\">ARGUMENT_NAM"
                                + "E; "
                                + "freistadt()>ARGUMENT>\"gruenden\">ARGUMENT_NAM"
                                + "E>\"bestaetigen\"; "
                                + "freistadt()>ARGUMENT>\"grundstueck\"; "
                                + "freistadt()>ARGUMENT>\"grundstueck\">\"anbieten"
                                + "\"; "
                                + "freistadt()>ARGUMENT>\"grundstueck\">\"anbieten"
                                + "\">ARGUMENT_PREIS; "
                                + "freistadt()>ARGUMENT>\"grundstueck\">\"anlegen\""
                                + "; "
                                + "freistadt()>ARGUMENT>\"grundstueck\">\"aufloese"
                                + "n\"; "
                                + "freistadt()>ARGUMENT>\"grundstueck\">\"ecke\"; "
                                + "freistadt()>ARGUMENT>\"grundstueck\">\"kaufen\";"
                                + " f"
                                + "reistadt()>ARGUMENT>\"grundstueck\">\"zurueckzi"
                                + "ehen\"; freistadt()>ARGUMENT>\"kasse\"; "
                                + "freistadt()>ARGUMENT>\"kasse\">\"abheben\"; "
                                + "freistadt()>ARGUMENT>\"kasse\">\"abheben\">ARGUM"
                                + "ENT_BETRAG; freistadt()>ARGUMENT>\"liste\"; "
                                + "freistadt()>ARGUMENT>\"raeumen\"; "
                                + "freistadt()>ARGUMENT>\"raeumen\">ARGUMENT_NAME"
                                + "; "
                                + "freistadt()>ARGUMENT>\"raeumen\">ARGUMENT_NAME"
                                + ">\"bestaetigen\"; "
                                + "freistadt()>ARGUMENT>\"rechte\"; "
                                + "freistadt()>ARGUMENT>\"rechte\">\"an\"; "
                                + "freistadt()>ARGUMENT>\"rechte\">\"an\">ARGUMENT_"
                                + "RECHT; freistadt()>ARGUMENT>\"rechte\">\"aus\"; "
                                + "freistadt()>ARGUMENT>\"rechte\">\"aus\">ARGUMENT"
                                + "_RECHT; freistadt()>ARGUMENT>\"regeln\"; "
                                + "freistadt()>ARGUMENT>\"regeln\">\"loeschen\"; "
                                + "freistadt()>ARGUMENT>\"regeln\">ARGUMENT_TEXT;"
                                + " freistadt()>ARGUMENT>\"stadtbuerger\"; "
                                + "freistadt()>ARGUMENT>\"stadtrecht\"; "
                                + "freistadt()>ARGUMENT>\"umbenennen\"; "
                                + "freistadt()>ARGUMENT>\"umbenennen\">\"neuer\"; "
                                + "freistadt()>ARGUMENT>\"umbenennen\">\"neuer\">\"bestaetigen\""),
                // 10.12.2026, F32: /hilfe befehle (Literal mit eigenem executes), /hilfe
                // mit Thema, /wiki und /wiki mit Thema.
                Map.entry("HilfeBefehle", "hilfe()>ARGUMENT; "
                        + "hilfe()>ARGUMENT>Hilfewerte.BEFEHLE; hilfe()>ARGUMENT>THEMA; "
                        + "wiki()>WIKI; wiki()>WIKI>THEMA"),
                // 06.12.2026: der eigene Stand und der Tipp fuer jeden, Liste, neue Woche und
                // Zuruecksetzen fuer das Team - jedes Literal vor einem Namen mit eigenem
                // executes.
                Map.entry("JagdBefehle",
                        "jagd()>ARGUMENT; jagd()>ARGUMENT>LISTE; jagd()>ARGUMENT>NEU; "
                                + "jagd()>ARGUMENT>TIPP; jagd()>ARGUMENT>ZURUECKSETZEN; "
                                + "jagd()>ARGUMENT>ZURUECKSETZEN>\"spieler\""),
                Map.entry("LadenBefehle",
                        "laden()>ARGUMENT; "
                                + "laden()>ARGUMENT>\"abholfach\"; "
                                + "laden()>ARGUMENT>\"kuendigen\"; "
                                + "laden()>ARGUMENT>\"liste\"; "
                                + "laden()>ARGUMENT>\"mieten\"; "
                                + "laden()>ARGUMENT>\"mieten\">ARGUMENT_NAME; "
                                + "laden()>ARGUMENT>\"name\"; "
                                + "laden()>ARGUMENT>\"name\">\"neuer\"; "
                                + "laden()>ARGUMENT>\"name\">\"neuer\">\"bestaetigen\"; "
                                + "laden()>ARGUMENT>\"verlaengern\""),
                Map.entry("LotterieBefehle",
                        "lotterie()>ARGUMENT; "
                                + "lotterie()>ARGUMENT>ZIEHEN"),
                Map.entry("MarktBefehle",
                        "markt()>ARGUMENT; markt()>ARGUMENT>\"liste\"; "
                                + "markt()>ARGUMENT>\"liste\">\"seite\"; "
                                + "markt()>ARGUMENT>\"suchen\"; "
                                + "markt()>ARGUMENT>\"suchen\">\"gegenstand\""),
                Map.entry("MeldeBefehle",
                        "melden()>ARGUMENT; "
                                + "melden()>ARGUMENT>\"spieler\"; "
                                + "melden()>ARGUMENT>\"spieler\">\"grund\""),
                Map.entry("MeldungBefehle",
                        "meldung()>\"nummer\"; meldung()>ARGUMENT; "
                                + "meldung()>ARGUMENT>ABSCHLIESSEN; "
                                + "meldung()>ARGUMENT>ABSCHLIESSEN>\"vermerk\"; "
                                + "meldung()>ARGUMENT>ABWEISEN; "
                                + "meldung()>ARGUMENT>ABWEISEN>\"vermerk\"; "
                                + "meldung()>ARGUMENT>ANNEHMEN; "
                                + "meldung()>ARGUMENT>HIN; "
                                + "meldung()>ARGUMENT>ZURUECKGEBEN"),
                Map.entry("MenueBefehle", "menu()>ARGUMENT"),
                Map.entry("ParzellenBefehle",
                        "anwesendeNamen()>\"spieler\"; "
                                + "anzahlGoldmark()>\"anzahl\"; "
                                // [K4] Die Kosmetik: ihr Name zum Anlegen und Ablegen,
                                // die drei Literale und die Stadt in der Bestaetigung.
                                + "kosmetikName()>\"posten\"; mark()>\"mark\"; "
                                + "mark()>\"mark\">\"verlauf\"; "
                                + "mitbauerNamen()>\"spieler\"; "
                                + "muenzhausZweig()>\"muenzhaus\"; "
                                + "muenzhausZweig()>\"muenzhaus\">\"ablegen\"; "
                                + "muenzhausZweig()>\"muenzhaus\">\"kaufen\"; "
                                + "muenzhausZweig()>\"muenzhaus\">\"kaufen\">\"besta"
                                + "etigen\"; "
                                + "muenzhausZweig()>\"muenzhaus\">\"kaufen\">\"besta"
                                + "etigen\">\"stadt\"; "
                                + "muenzhausZweig()>\"muenzhaus\">\"kosmetik\"; "
                                + "muenzhausZweig()>\"muenzhaus\">\"tragen\"; "
                                + "muenzhausZweig()>\"muenzhaus\">\"verlauf\"; "
                                + "parzelle()>\"parzelle\"; "
                                + "parzelle()>\"parzelle\">\"aufgeben\"; "
                                + "parzelle()>\"parzelle\">\"aufgeben\">\"bestaetige"
                                + "n\"; "
                                + "parzelle()>\"parzelle\">\"aufgeben\">\"bestaetige"
                                + "n\">\"x\"; "
                                + "parzelle()>\"parzelle\">\"aufgeben\">\"bestaetige"
                                + "n\">\"x\">\"z\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"abschaetzen\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"alles\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"alles\">\""
                                + "abschaetzen\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"alles\">\""
                                + "bestaetigen\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"alles\">\""
                                + "bestaetigen\">\"x\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"alles\">\""
                                + "bestaetigen\">\"x\">\"z\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"bestaeti"
                                + "gen\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"bestaeti"
                                + "gen\">\"x\"; "
                                + "parzelle()>\"parzelle\">\"auftrennen\">\"bestaeti"
                                + "gen\">\"x\">\"z\"; parzelle()>\"parzelle\">\"info\"; "
                                + "parzelle()>\"parzelle\">\"liste\"; "
                                + "parzelle()>\"parzelle\">\"mitbauer\"; "
                                + "parzelle()>\"parzelle\">\"mitbauer\">\"hinzu\"; "
                                + "parzelle()>\"parzelle\">\"mitbauer\">\"weg\"; "
                                + "parzelle()>\"parzelle\">\"nehmen\"; "
                                // [R61b] Heimreise und zufaellige Parzelle.
                                + "parzelle()>\"parzelle\">Grundwahl.HEIM; "
                                + "parzelle()>\"parzelle\">Grundwahl.HEIM>\"x\"; "
                                + "parzelle()>\"parzelle\">Grundwahl.HEIM>\"x\">\"z\"; "
                                + "parzelle()>\"parzelle\">Grundwahl.ZUFALL; "
                                + "parzelle()>\"parzelle\">Grundwahl.ZUFALL>Grundwahl.BESTAETIGEN; "
                                + "parzelle()>\"parzelle\">Grundwahl.ZUFALL>Grundwahl.BESTAETIGEN>\"anzahl\"; "
                                + "parzelle()>\"parzelle\">Grundwahl.ZUFALL>Grundwahl.BESTAETIGEN>\"anzahl\">\"preis\"; "
                                + "postenName()>\"posten\"; "
                                + "tauschZweig()>\"tauschen\"; "
                                + "tauschZweig()>\"tauschen\">\"kaufen\"; "
                                + "tauschZweig()>\"tauschen\">\"verkaufen\"; "
                                + "zusammenlegenZweig()>\"zusammenlegen\"; "
                                + "zusammenlegenZweig()>\"zusammenlegen\">richtun"
                                + "g.wort(); "
                                + "zusammenlegenZweig()>\"zusammenlegen\">richtun"
                                + "g.wort()>\"bestaetigen\"; "
                                + "zusammenlegenZweig()>\"zusammenlegen\">richtun"
                                + "g.wort()>\"bestaetigen\">\"x\"; "
                                + "zusammenlegenZweig()>\"zusammenlegen\">richtun"
                                + "g.wort()>\"bestaetigen\">\"x\">\"z\""),
                Map.entry("PortalBefehle",
                        "portal()>ARGUMENT; portal()>ARGUMENT>ECKE; "
                                + "portal()>ARGUMENT>ENTFERNEN; "
                                + "portal()>ARGUMENT>ENTFERNEN>WELT; "
                                + "portal()>ARGUMENT>LISTE; "
                                + "portal()>ARGUMENT>NEULADEN; "
                                + "portal()>ARGUMENT>SETZEN; "
                                + "portal()>ARGUMENT>SETZEN>WELT"),
                Map.entry("RangBefehle", "rang()>ARGUMENT; rang()>ARGUMENT>\"leiter\""),
                Map.entry("RegelnBefehle",
                        "regeln()>ARGUMENT; "
                                + "regeln()>ARGUMENT>ANNEHMEN; "
                                + "regeln()>ARGUMENT>IM_CHAT"),
                Map.entry("RueckrollBefehle",
                        "zurueck()>ZURUECK; "
                                + "zurueck()>ZURUECK>\"radius\"; "
                                + "zurueck()>ZURUECK>\"radius\">\"minuten\"; "
                                + "zurueck()>ZURUECK>\"radius\">\"minuten\">BEI; "
                                + "zurueck()>ZURUECK>\"radius\">\"minuten\">BEI>\"we"
                                + "lt\"; "
                                + "zurueck()>ZURUECK>\"radius\">\"minuten\">BEI>\"we"
                                + "lt\">\"x\"; "
                                + "zurueck()>ZURUECK>\"radius\">\"minuten\">BEI>\"we"
                                + "lt\">\"x\">\"y\"; "
                                + "zurueck()>ZURUECK>\"radius\">\"minuten\">BEI>\"we"
                                + "lt\">\"x\">\"y\">\"z\"; "
                                // Spielerfilter des Truhen-Rueckwegs [G42 Nacharbeit]
                                + "zurueck()>ZURUECK>\"radius\">\"minuten\">BEI>\"we"
                                + "lt\">\"x\">\"y\">\"z\">SPIELER"),
                Map.entry("RueckwegBefehle", "zurueck()>\"zurueck\""),
                Map.entry("ShopBefehle",
                        "shop()>\"shop\"; shop()>\"shop\">\"bund\"; "
                                + "shop()>\"shop\">\"bund\">\"einlesen\"; "
                                + "shop()>\"shop\">\"bund\">\"einlesen\">\"radius\"; "
                                + "shop()>\"shop\">\"freigaben\"; "
                                + "shop()>\"shop\">\"freigeben\"; "
                                + "shop()>\"shop\">\"freigeben\">\"name\"; "
                                + "shop()>\"shop\">\"liste\"; "
                                + "shop()>\"shop\">\"liste\">\"seite\"; "
                                // /shop loesen [B43 Nacharbeit]: Team-Weg, unerreichbare Kiste
                                + "shop()>\"shop\">\"loesen\"; "
                                + "shop()>\"shop\">\"loesen\">\"x\"; "
                                + "shop()>\"shop\">\"loesen\">\"x\">\"y\"; "
                                + "shop()>\"shop\">\"loesen\">\"x\">\"y\">\"z\"; "
                                + "shop()>\"shop\">\"loesen\">\"x\">\"y\">\"z\">\"bes"
                                + "taetigen\"; "
                                // Die Shopbesitzer-Meldung [K44 Nacharbeit]
                                + "shop()>\"shop\">\"meldung\"; "
                                + "shop()>\"shop\">\"meldung\">\"aus\"; "
                                + "shop()>\"shop\">\"meldung\">\"sammel\"; "
                                + "shop()>\"shop\">\"meldung\">\"sofort\"; "
                                + "shop()>\"shop\">\"sperren\"; "
                                + "shop()>\"shop\">\"sperren\">\"name\""),
                Map.entry("SpielzeitBefehle",
                        "spielzeit()>\"spielzeit\"; "
                                + "spielzeit()>\"spielzeit\">\"spieler\""),
                // 07.12.2026: /steuer - Stand und das Literal zahlen, jedes mit eigenem
                // executes.
                Map.entry("SteuerBefehle",
                        "steuer()>ARGUMENT; steuer()>ARGUMENT>ZAHLEN"),
                // 07.12.2026, C3: /bankfach - jedes Literal und jedes Argument mit eigenem
                // executes.
                Map.entry("BankfachBefehle",
                        "bankfach()>ARGUMENT; bankfach()>ARGUMENT>KUENDIGEN; "
                                + "bankfach()>ARGUMENT>KUENDIGEN>\"nr\"; "
                                + "bankfach()>ARGUMENT>KUENDIGEN>\"nr\">BESTAETIGEN; "
                                + "bankfach()>ARGUMENT>LISTE; bankfach()>ARGUMENT>MIETEN; "
                                + "bankfach()>ARGUMENT>MIETEN>\"groesse\"; "
                                + "bankfach()>ARGUMENT>MIETEN>\"groesse\">BESTAETIGEN; "
                                + "bankfach()>ARGUMENT>ZAHLEN"),
                // 07.12.2026: /spenden und /bundesprojekt - jedes Literal und jedes
                // Zwischenargument mit eigenem executes.
                Map.entry("SpendenBefehle",
                        "bundesprojekt()>\"bundesprojekt\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"beschreibung\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"beschreibung\">\"projekt\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"beschreibung\">\"projekt\">\"text\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"gebaut\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"gebaut\">\"projekt\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"liste\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"neu\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"neu\">\"projekt\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"neu\">\"projekt\">\"ziel\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"neu\">\"projekt\">\"ziel\">\"name\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"schliessen\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"schliessen\">\"projekt\"; "
                                + "bundesprojekt()>\"bundesprojekt\">\"schliessen\">\"projekt\">BESTAETIGEN; "
                                + "spenden()>\"spenden\"; "
                                + "spenden()>\"spenden\">\"betrag\"; "
                                + "spenden()>\"spenden\">\"betrag\">\"projekt\"; "
                                + "spenden()>\"spenden\">\"betrag\">\"projekt\">BESTAETIGEN"),
                // 07.12.2026: /schmied - jedes Literal mit eigenem executes.
                Map.entry("SchmiedBefehle",
                        "schmied()>\"schmied\"; "
                                // Gravur [07.12.2026, E5]: Restargument text, Literal entfernen
                                // neben dem Farbargument mit eigenem executes.
                                + "schmied()>\"schmied\">\"gravur\"; "
                                + "schmied()>\"schmied\">\"gravur\">\"farbe\"; "
                                + "schmied()>\"schmied\">\"gravur\">\"farbe\">\"text\"; "
                                + "schmied()>\"schmied\">\"gravur\">"
                                + "Schmiedeliste.VERBOTENER_MUSTERNAME; "
                                + "schmied()>\"schmied\">\"gravur\">"
                                + "Schmiedeliste.VERBOTENER_MUSTERNAME>BESTAETIGEN; "
                                // Verzierungen [07.12.2026, E4].
                                + "schmied()>\"schmied\">\"muster\"; "
                                + "schmied()>\"schmied\">\"muster\">\"freischalten\"; "
                                + "schmied()>\"schmied\">\"muster\">\"freischalten\">\"muster\"; "
                                + "schmied()>\"schmied\">\"muster\">\"freischalten\">\"muster\""
                                + ">BESTAETIGEN; "
                                + "schmied()>\"schmied\">\"muster\">\"liste\"; "
                                + "schmied()>\"schmied\">\"reparieren\"; "
                                + "schmied()>\"schmied\">\"reparieren\">BESTAETIGEN; "
                                + "schmied()>\"schmied\">\"verzieren\"; "
                                + "schmied()>\"schmied\">\"verzieren\">\"muster\"; "
                                + "schmied()>\"schmied\">\"verzieren\">\"muster\">\"material\"; "
                                + "schmied()>\"schmied\">\"verzieren\">\"muster\">\"material\""
                                + ">BESTAETIGEN; "
                                + "schmied()>\"schmied\">\"verzieren\">"
                                + "Schmiedeliste.VERBOTENER_MUSTERNAME; "
                                + "schmied()>\"schmied\">\"verzieren\">"
                                + "Schmiedeliste.VERBOTENER_MUSTERNAME>BESTAETIGEN; "
                                // Spezialwerkzeuge [08.12.2026, E3, J5a].
                                + "schmied()>\"schmied\">\"werkzeug\"; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"ersatz\"; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"ersatz\">\"art\"; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"ersatz\">\"art\">BESTAETIGEN; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"kaufen\"; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"kaufen\">\"art\"; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"kaufen\">\"art\">BESTAETIGEN; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"reparieren\"; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"reparieren\">\"art\"; "
                                + "schmied()>\"schmied\">\"werkzeug\">\"reparieren\">\"art\">"
                                + "BESTAETIGEN; "
                                + "schmied()>\"schmied\">\"zaehler\"; "
                                + "schmied()>\"schmied\">\"zaehler\">BESTAETIGEN"),
                Map.entry("StrafBefehle",
                        "bannliste()>ARGUMENT_BANNLISTE; "
                                + "strafe()>ARGUMENT; "
                                + "strafe()>ARGUMENT>AUFHEBEN; "
                                + "strafe()>ARGUMENT>AUFHEBEN>\"nummer\"; "
                                + "strafe()>ARGUMENT>AUFHEBEN>\"nummer\">\"grund\";"
                                + " strafe()>ARGUMENT>VERLAUF; "
                                + "strafe()>ARGUMENT>VERLAUF>\"spieler\"; "
                                + "zweigFuer()>\"spieler\"; "
                                + "zweigFuer()>\"spieler\">\"dauer\"; "
                                + "zweigFuer()>\"spieler\">\"dauer\">\"grund\"; "
                                + "zweigFuer()>\"spieler\">\"grund\"; "
                                + "zweigFuer()>art.kuerzel()"),
                Map.entry("TeamBefehle",
                        "team()>\"rolle\"; team()>ARGUMENT; "
                                + "team()>ARGUMENT>GIB; "
                                + "team()>ARGUMENT>GIB>\"spieler\"; "
                                + "team()>ARGUMENT>NIMM; "
                                + "team()>ARGUMENT>NIMM>\"spieler\"; "
                                + "team()>ARGUMENT>ROLLEN; "
                                + "team()>ARGUMENT>ZEIGEN; "
                                + "team()>ARGUMENT>ZEIGEN>\"spieler\""),
                // Schritt 17: EIN Knoten, ohne Argument - der Code betrifft immer den
                // Tippenden selbst.
                Map.entry("VerknuepfBefehle", "verknuepfen()>ARGUMENT"),
                // Plan 12b.7: der nackte Befehl (die Benutzung) und der Code als
                // greedyString - beide unter demselben Riegel.
                Map.entry("GutscheinBefehle",
                        "gutschein()>ARGUMENT; gutschein()>ARGUMENT>CODE"),
                // 05.12.2026: der eigene Stand fuer jeden, Liste und Zuruecksetzen fuer
                // das Team - das Literal ohne Namen mit eigenem executes.
                Map.entry("FundBefehle",
                        "funde()>ARGUMENT; funde()>ARGUMENT>LISTE; "
                                + "funde()>ARGUMENT>ZURUECKSETZEN; "
                                + "funde()>ARGUMENT>ZURUECKSETZEN>\"spieler\""),
                // 05.12.2026: Uebersicht, Zeitfahren, Bestzeiten und Anmeldung fuer jeden,
                // das Zuruecksetzen fuer das Team - jedes Literal vor einem Namen mit
                // eigenem executes.
                // 05.12.2026: der Stand und drei Literale - jedes mit eigenem executes.
                Map.entry("RundgangBefehle",
                        "rundgang()>ARGUMENT; rundgang()>ARGUMENT>AN; "
                                + "rundgang()>ARGUMENT>AUS; rundgang()>ARGUMENT>NEU"),
                Map.entry("RennBefehle",
                        "rennen()>ARGUMENT; rennen()>ARGUMENT>ABBRECHEN; "
                                + "rennen()>ARGUMENT>ANMELDEN; rennen()>ARGUMENT>BESTZEITEN; "
                                + "rennen()>ARGUMENT>NOCHMAL; "
                                + "rennen()>ARGUMENT>START; rennen()>ARGUMENT>STOP; "
                                + "rennen()>ARGUMENT>TRAINING; rennen()>ARGUMENT>WERTUNG; "
                                + "rennen()>ARGUMENT>ZURUECK; "
                                + "rennen()>ARGUMENT>ZURUECKSETZEN; "
                                + "rennen()>ARGUMENT>ZURUECKSETZEN>\"spieler\"; "
                                + "streckenargument()>\"strecke\""),
                Map.entry("HandelBefehle",
                        "handel()>\"handel\"; handel()>\"handel\">\"spieler\""),
                // 07.12.2026: /zuhause. Die Ernte liest TEXTUELL: Die vier Zweige aus
                // haengeEigeneAn (setzen, entfernen, liste, kaufen) stehen darum unter
                // zuhause(), obwohl WarpBefehle sie ebenfalls an /warp haengt - dort mit
                // dem Riegel freimarken.reisen der warp-Wurzel. listeFuerWarp() und
                // spielerZweig() sind die zwei /warp-eigenen Teile.
                Map.entry("HeimatBefehle",
                        "listeFuerWarp()>\"liste\"; "
                                + "listeFuerWarp()>\"liste\">\"spieler\"; "
                                + "spielerZweig()>\"spieler\"; "
                                + "spielerZweig()>\"spieler\">\"spieler\"; "
                                + "spielerZweig()>\"spieler\">\"spieler\">\"warp\"; "
                                + "zuhause()>\"zuhause\"; "
                                + "zuhause()>\"zuhause\">\"entfernen\"; "
                                + "zuhause()>\"zuhause\">\"entfernen\">\"name\"; "
                                + "zuhause()>\"zuhause\">\"kaufen\"; "
                                + "zuhause()>\"zuhause\">\"kaufen\">\"bestaetigen\"; "
                                + "zuhause()>\"zuhause\">\"liste\"; "
                                + "zuhause()>\"zuhause\">\"name\"; "
                                + "zuhause()>\"zuhause\">\"setzen\"; "
                                + "zuhause()>\"zuhause\">\"setzen\">\"name\""),
                Map.entry("WarpBefehle",
                        "warp()>\"warp\"; warp()>\"warp\">\"freistadt\"; "
                                + "warp()>\"warp\">\"freistadt\">\"stadt\"; "
                                + "warp()>\"warp\">\"ziel\"; "
                                + "warp()>\"warp\">Weitreise.ARGUMENT"),
                // 06.12.2026: /weg - die Liste, das Literal aus und das Zielwort, jedes mit
                // eigenem executes.
                Map.entry("WegBefehle",
                        "weg()>ARGUMENT; weg()>ARGUMENT>\"ziel\"; weg()>ARGUMENT>AUS"),
                // 07.12.2026, C4: /werbung - jedes Literal und jedes Argument mit eigenem
                // executes; "text" ist ein Restargument mit bestaetigen am Ende.
                Map.entry("WerbungBefehle",
                        "werbung()>ARGUMENT; werbung()>ARGUMENT>AUSHANG; "
                                + "werbung()>ARGUMENT>AUSHANG>\"wochen\"; "
                                + "werbung()>ARGUMENT>AUSHANG>\"wochen\">\"text\"; "
                                + "werbung()>ARGUMENT>ENTFERNEN; "
                                + "werbung()>ARGUMENT>ENTFERNEN>\"id\"; "
                                + "werbung()>ARGUMENT>LISTE; werbung()>ARGUMENT>MARKT; "
                                + "werbung()>ARGUMENT>MARKT>\"nr\"; "
                                + "werbung()>ARGUMENT>MARKT>\"nr\">\"tage\"; "
                                + "werbung()>ARGUMENT>MARKT>\"nr\">\"tage\">BESTAETIGEN; "
                                + "werbung()>ARGUMENT>VERLAENGERN; "
                                + "werbung()>ARGUMENT>VERLAENGERN>\"id\"; "
                                + "werbung()>ARGUMENT>VERLAENGERN>\"id\">\"wochen\"; "
                                + "werbung()>ARGUMENT>VERLAENGERN>\"id\">\"wochen\">BESTAETIGEN"),
                Map.entry("WerderBefehle",
                        "werder()>ARGUMENT; "
                                + "werder()>ARGUMENT>\"liste\"; "
                                + "werder()>ARGUMENT>\"name\"; "
                                + "werder()>ARGUMENT>\"name\">\"neuer\"; "
                                + "werder()>ARGUMENT>\"name\">\"neuer\">\"bestaetigen\"; "
                                + "werder()>ARGUMENT>ARGUMENT_HAFEN; "
                                + "werder()>ARGUMENT>ARGUMENT_HAFEN>\"nehmen\"; "
                                // [R61b] Heimreise und zufaellige Insel.
                                + "werder()>ARGUMENT>Grundwahl.HEIM; "
                                + "werder()>ARGUMENT>Grundwahl.HEIM>\"x\"; "
                                + "werder()>ARGUMENT>Grundwahl.HEIM>\"x\">\"z\"; "
                                + "werder()>ARGUMENT>Grundwahl.ZUFALL; "
                                + "werder()>ARGUMENT>Grundwahl.ZUFALL>Grundwahl.BESTAETIGEN; "
                                + "werder()>ARGUMENT>Grundwahl.ZUFALL>Grundwahl.BESTAETIGEN>\"anzahl\"; "
                                + "werder()>ARGUMENT>Grundwahl.ZUFALL>Grundwahl.BESTAETIGEN>\"anzahl\">\"preis\""),
                Map.entry("ChronikBefehle",
                        "chronik()>\"chronik\"; chronik()>\"chronik\">\"entfernen\"; "
                                + "chronik()>\"chronik\">\"entfernen\">\"nummer\"; "
                                + "chronik()>\"chronik\">\"seite\""),
                Map.entry("TerminBefehle",
                        "nummerArgument()>\"nummer\"; "
                                + "termine()>ARGUMENT; "
                                + "termine()>ARGUMENT>\"absagen\"; "
                                + "termine()>ARGUMENT>\"beschreiben\"; "
                                + "termine()>ARGUMENT>\"dabei\"; "
                                + "termine()>ARGUMENT>\"dauer\"; "
                                + "termine()>ARGUMENT>\"doch-nicht\"; "
                                + "termine()>ARGUMENT>\"entfernen\"; "
                                + "termine()>ARGUMENT>\"neu\"; "
                                + "termine()>ARGUMENT>\"preis\"; "
                                + "termine()>ARGUMENT>\"preis\">\"spieler\"; "
                                + "termine()>ARGUMENT>\"preis\">\"spieler\">\"mark\"; "
                                + "termine()>ARGUMENT>\"verschieben\"; "
                                + "termine()>ARGUMENT>\"zeigen\"; "
                                + "textArgument()>\"text\""),
                Map.entry("WettbewerbBefehle",
                        "wettbewerb()>ARGUMENT; "
                                + "wettbewerb()>ARGUMENT>ANMELDEN"),
                // /auftrag [A14, A21] - Team: streitfaelle, entscheiden, entfernen (jedes
                // Literal mit executes).
                Map.entry("AuftragBefehle",
                        "auftrag()>\"auftrag\"; "
                                + "auftrag()>\"auftrag\">\"entfernen\"; "
                                + "auftrag()>\"auftrag\">\"entfernen\">\"nr\"; "
                                + "auftrag()>\"auftrag\">\"entfernen\">\"nr\">\"grund\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\">\"nr\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\">\"nr\">\"geber\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\">\"nr\">\"geber\">\"vermerk\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\">\"nr\">\"nehmer\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\">\"nr\">\"nehmer\">\"vermerk\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\">\"nr\">\"teilen\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\">\"nr\">\"teilen\">\"prozent\"; "
                                + "auftrag()>\"auftrag\">\"entscheiden\">\"nr\">\"teilen\">\"prozent\">\"vermerk\"; "
                                + "auftrag()>\"auftrag\">\"streitfaelle\""),
                // /lockmittel [Q45 G3] - Preisliste, kaufen mit Art und gesehenem Preis.
                Map.entry("LockmittelBefehle",
                        "lockmittel()>\"lockmittel\"; "
                                + "lockmittel()>\"lockmittel\">\"kaufen\"; "
                                + "lockmittel()>\"lockmittel\">\"kaufen\">\"art\"; "
                                + "lockmittel()>\"lockmittel\">\"kaufen\">\"art\">\"preis\""),
                // /ueberfall [R49b G49b] - ohne Wort: die Seite im Chat.
                Map.entry("UeberfallBefehle", "ueberfall()>\"ueberfall\""),
                // /frage [R56 J56] - ohne Text die Benutzung, mit Text die Frage (auch ok).
                Map.entry("KiFrageBefehle", "frage()>NAME; frage()>NAME>TEXT"),
                // /vorrat [A31] - Stand, kaufen (Angebot, bestaetigen, mit Preis), feuerwerk.
                // /auktion [H44b] - Stand, liste, einstellen, bieten, zurueckziehen.
                Map.entry("AuktionBefehle",
                        "auktion()>\"auktion\"; "
                                + "auktion()>\"auktion\">\"bieten\"; "
                                + "auktion()>\"auktion\">\"bieten\">\"nr\"; "
                                + "auktion()>\"auktion\">\"bieten\">\"nr\">\"betrag\"; "
                                + "auktion()>\"auktion\">\"einstellen\"; "
                                + "auktion()>\"auktion\">\"einstellen\">\"stunden\"; "
                                + "auktion()>\"auktion\">\"einstellen\">\"stunden\">\"startgebot\"; "
                                + "auktion()>\"auktion\">\"einstellen\">\"stunden\">\"startgebot\">\"sofortkauf\"; "
                                + "auktion()>\"auktion\">\"liste\"; "
                                + "auktion()>\"auktion\">\"liste\">\"seite\"; "
                                + "auktion()>\"auktion\">\"zurueckziehen\"; "
                                + "auktion()>\"auktion\">\"zurueckziehen\">\"nr\""),
                Map.entry("VorratBefehle",
                        "vorrat()>\"vorrat\"; "
                                + "vorrat()>\"vorrat\">\"ausruf\"; "
                                + "vorrat()>\"vorrat\">\"ausruf\">\"text\"; "
                                + "vorrat()>\"vorrat\">\"feuerwerk\"; "
                                + "vorrat()>\"vorrat\">\"kaufen\"; "
                                + "vorrat()>\"vorrat\">\"kaufen\">\"ware\"; "
                                + "vorrat()>\"vorrat\">\"kaufen\">\"ware\">\"bestaetigen\"; "
                                + "vorrat()>\"vorrat\">\"kaufen\">\"ware\">\"bestaetigen\">\"preis\"; "
                                + "vorrat()>\"vorrat\">\"kaufen\">\"ware\">\"bestaetigen\">\"preis\">\"ladungen\"; "
                                + "vorrat()>\"vorrat\">\"konfetti\"; "
                                + "vorrat()>\"vorrat\">\"konfetti\">\"an\"; "
                                + "vorrat()>\"vorrat\">\"konfetti\">\"aus\""),
                // /buendnis [A39] - Buendnisse und Buendnis-Chat.
                Map.entry("BuendnisBefehle",
                        "buendnis()>\"buendnis\"; "
                                + "buendnis()>\"buendnis\">\"ablehnen\"; "
                                + "buendnis()>\"buendnis\">\"ablehnen\">ARGUMENT_NAME; "
                                + "buendnis()>\"buendnis\">\"annehmen\"; "
                                + "buendnis()>\"buendnis\">\"annehmen\">ARGUMENT_NAME; "
                                + "buendnis()>\"buendnis\">\"aufloesen\"; "
                                + "buendnis()>\"buendnis\">\"aufloesen\">BESTAETIGEN; "
                                + "buendnis()>\"buendnis\">\"austreten\"; "
                                + "buendnis()>\"buendnis\">\"austreten\">BESTAETIGEN; "
                                + "buendnis()>\"buendnis\">\"auszahlen\"; "
                                + "buendnis()>\"buendnis\">\"auszahlen\">ARGUMENT_STADT; "
                                + "buendnis()>\"buendnis\">\"auszahlen\">ARGUMENT_STADT"
                                + ">ARGUMENT_BETRAG; "
                                + "buendnis()>\"buendnis\">\"chat\"; "
                                + "buendnis()>\"buendnis\">\"chat\">ARGUMENT_TEXT; "
                                + "buendnis()>\"buendnis\">\"einladen\"; "
                                + "buendnis()>\"buendnis\">\"einladen\">ARGUMENT_STADT; "
                                + "buendnis()>\"buendnis\">\"einzahlen\"; "
                                + "buendnis()>\"buendnis\">\"einzahlen\">ARGUMENT_BETRAG; "
                                + "buendnis()>\"buendnis\">\"fuehrung\"; "
                                + "buendnis()>\"buendnis\">\"fuehrung\">ARGUMENT_STADT; "
                                + "buendnis()>\"buendnis\">\"gruenden\"; "
                                + "buendnis()>\"buendnis\">\"gruenden\">ARGUMENT_NAME; "
                                + "buendnis()>\"buendnis\">\"gruenden\">ARGUMENT_NAME"
                                + ">BESTAETIGEN; "
                                + "buendnis()>\"buendnis\">\"kasse\"; "
                                + "buendnis()>\"buendnis\">\"liste\"; "
                                + "buendnis()>\"buendnis\">\"reise\"; "
                                + "buendnis()>\"buendnis\">\"reise\">ARGUMENT_STADT; "
                                + "buendnis()>\"buendnis\">\"spenden\"; "
                                + "buendnis()>\"buendnis\">\"spenden\">ARGUMENT_BETRAG; "
                                + "buendnis()>\"buendnis\">\"umbenennen\"; "
                                + "buendnis()>\"buendnis\">\"umbenennen\">ARGUMENT_NAME; "
                                + "buendnis()>\"buendnis\">\"umbenennen\">ARGUMENT_NAME"
                                + ">BESTAETIGEN"),
                // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
                // /haus [08.12.2026, B2] - jedes Literal und jedes Zwischenargument mit
                // eigenem executes; ENTFERNE steht neben dem Spielerargument.
                Map.entry("HausBefehle",
                        "haus()>ARGUMENT; "
                                + "haus()>ARGUMENT>GAST; "
                                + "haus()>ARGUMENT>GAST>\"spieler\"; "
                                + "haus()>ARGUMENT>GAST>ENTFERNE; "
                                + "haus()>ARGUMENT>GAST>ENTFERNE>\"spieler\"; "
                                + "haus()>ARGUMENT>HEIM; "
                                + "haus()>ARGUMENT>HEIM>\"haus\"; "
                                + "haus()>ARGUMENT>KUENDIGEN; "
                                + "haus()>ARGUMENT>KUENDIGEN>\"haus\"; "
                                + "haus()>ARGUMENT>KUENDIGEN>\"haus\">BESTAETIGEN; "
                                + "haus()>ARGUMENT>LISTE; "
                                + "haus()>ARGUMENT>MIETEN; "
                                + "haus()>ARGUMENT>MIETEN>\"haus\"; "
                                + "haus()>ARGUMENT>MIETEN>\"haus\">BESTAETIGEN; "
                                + "haus()>ARGUMENT>RAEUMEN; "
                                + "haus()>ARGUMENT>RAEUMEN>\"haus\"; "
                                + "haus()>ARGUMENT>RAEUMEN>\"haus\">\"grund\"; "
                                + "haus()>ARGUMENT>ZAHLEN"),
                Map.entry("HeiratBefehle",
                        "heirat()>\"heirat\"; "
                                + "heirat()>\"heirat\">\"ablehnen\"; "
                                + "heirat()>\"heirat\">\"annehmen\"; "
                                + "heirat()>\"heirat\">\"antrag\"; "
                                + "heirat()>\"heirat\">\"antrag\">\"spieler\"; "
                                + "heirat()>\"heirat\">\"scheidung\"; "
                                + "heirat()>\"heirat\">\"scheidung\">\"bestaetigen\"; "
                                + "heirat()>\"heirat\">\"scheidung\">\"bestaetigen\">\"preis\"; "
                                + "heirat()>\"heirat\">\"scheidung\">\"zuruecknehmen\"; "
                                + "heirat()>\"heirat\">\"trauung\"; "
                                + "heirat()>\"heirat\">\"trauung\">\"bestaetigen\"; "
                                + "heirat()>\"heirat\">\"trauung\">\"bestaetigen\">\"preis\"; "
                                + "heirat()>\"heirat\">\"zuhause\"; "
                                + "heirat()>\"heirat\">\"zuhause\">\"setzen\""),
                // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
                // C8: /pferd - rufen und heim, je mit eigenem executes; ohne Zusatz eine Zeile.
                Map.entry("PferdBefehle",
                        "pferd()>\"pferd\"; pferd()>\"pferd\">\"heim\"; "
                                + "pferd()>\"pferd\">\"rufen\""),
                // C12: /mitglied - Stand, abzeichen an|aus, tafel an|aus; jedes Literal mit executes.
                Map.entry("MitgliedBefehle",
                        "mitglied()>\"mitglied\"; "
                                + "mitglied()>\"mitglied\">\"abzeichen\"; "
                                + "mitglied()>\"mitglied\">\"abzeichen\">\"an\"; "
                                + "mitglied()>\"mitglied\">\"abzeichen\">\"aus\"; "
                                + "mitglied()>\"mitglied\">\"tafel\"; "
                                + "mitglied()>\"mitglied\">\"tafel\">\"an\"; "
                                + "mitglied()>\"mitglied\">\"tafel\">\"aus\""),
                // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
                // [D40] /zweitkonten SPIELER - Blatt am Argument.
                Map.entry("ZweitkontenBefehle",
                        "zweitkonten()>\"zweitkonten\"; zweitkonten()>\"zweitkonten\">SPIELER"),
                // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
                // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
                // [V45] /hochwald.
                Map.entry("HochwaldBefehle",
                        "hochwald()>ARGUMENT; "
                                + "hochwald()>ARGUMENT>\"aufgeben\"; "
                                + "hochwald()>ARGUMENT>\"aufgeben\">\"bestaetigen\"; "
                                + "hochwald()>ARGUMENT>\"liste\"; "
                                + "hochwald()>ARGUMENT>\"sichern\""),
                // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
                Map.entry("WolkeBefehle",
                        "anwesendeNamen()>\"spieler\"; "
                                + "aufgabenNamen()>\"aufgabe\"; "
                                + "biomnamen()>\"biom\"; "
                                + "mitbauerNamen()>\"spieler\"; "
                                + "wolke()>ARGUMENT; "
                                + "wolke()>ARGUMENT>\"abgeben\"; "
                                + "wolke()>ARGUMENT>\"aufgaben\"; "
                                + "wolke()>ARGUMENT>\"biom\"; "
                                + "wolke()>ARGUMENT>\"heim\"; "
                                + "wolke()>ARGUMENT>\"liste\"; "
                                + "wolke()>ARGUMENT>\"mitbauer\"; "
                                + "wolke()>ARGUMENT>\"mitbauer\">\"dazu\"; "
                                + "wolke()>ARGUMENT>\"mitbauer\">\"weg\"; "
                                + "wolke()>ARGUMENT>\"nehmen\"; "
                                + "wolke()>ARGUMENT>\"punkte\"; "
                                + "wolke()>ARGUMENT>\"rangliste\"; "
                                + "wolke()>ARGUMENT>\"zuruecksetzen\"; "
                                + "wolke()>ARGUMENT>\"zuruecksetzen\">\"bestaetige"
                                + "n\""));

    @Test
    @DisplayName("31eg - jeder Befehlsweg steht in der Tafel")
    void jederBefehlswegStehtInDerTafel() {
        var gefunden = new TreeMap<String, String>();
        int knoten = 0;
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString().replace(".java", "");
            if (!name.endsWith("Befehle")) {
                continue;
            }
            var wege = new TreeSet<String>();
            for (String[] eintrag : befehlsernte(Quellen.text(datei))) {
                wege.add(eintrag[0]);
                knoten++;
            }
            gefunden.put(name, String.join("; ", wege));
        }
        // DER BLINDHEITSRIEGEL. Findet der Leser nichts mehr - umbenannte Dateien,
        // ein anderer Baukasten als Commands.literal -, dann waere diese Tafel
        // gruen, ohne einen einzigen Zweig geprueft zu haben.
        assertTrue(knoten >= 200,
                "nur " + knoten + " Knoten in " + gefunden.size() + " Klassen gefunden"
                        + " - dann liest diese Tafel die Befehlsbaeume nicht mehr,"
                        + " und sie ist gruen, ohne etwas geprueft zu haben");
        assertEquals(new TreeSet<>(PFADE_JE_BEFEHLSKLASSE.keySet()),
                new TreeSet<>(gefunden.keySet()),
                "Es gibt eine Befehlsklasse mehr oder weniger als in der Tafel."
                        + " Eine neue gehoert hier eingetragen - und dann auch in"
                        + " die plugin.yml und an den Baum von FreimarkenPlugin,"
                        + " sonst gibt es den Befehl nicht.");
        var anders = new TreeMap<String, String>();
        for (var eintrag : gefunden.entrySet()) {
            String erwartet = PFADE_JE_BEFEHLSKLASSE.get(eintrag.getKey());
            if (!eintrag.getValue().equals(erwartet)) {
                anders.put(eintrag.getKey(), "erwartet [" + erwartet + "] gefunden ["
                        + eintrag.getValue() + "]");
            }
        }
        assertEquals(Map.of(), anders,
                "Die Befehlswege dieser Klassen sind andere als in der Tafel."
                        + " Ist ein Weg WEGGEFALLEN, gibt es den Befehl nicht mehr -"
                        + " ein Spieler bekommt \"Unknown command\", und ausser dieser"
                        + " Tafel sagt es keine Probe. Hat ein Weg einen anderen"
                        + " VATER, ist ein Unterbaum umgehaengt - dann fuehrt er"
                        + " womoeglich ohne den Riegel seines alten Vaters zur"
                        + " Tat. Ist einer DAZUGEKOMMEN, gehoert er hier"
                        + " eingetragen: " + anders);
    }

    /**
     * Je Befehlsklasse: welcher WEG welchen Rechteriegel traegt.
     *
     * <p><b>Der Fund:</b> 58 Riegel stehen in den Befehlsbaeumen, und nur die von
     * {@code BundBefehle} hielt eine Probe - jene Klasse ist dieselbe, die auch
     * bei 31eg als einzige ohne Luecke war. Faellt der Riegel an
     * {@code /freistadt raeumen} weg, loescht jeder Spieler eine fremde Stadt,
     * und jede andere Probe bleibt gruen.
     *
     * <p><b>Gehalten wird die PAARUNG, nicht die Zahl:</b> Eine Tafel, die nur
     * Riegel zaehlt, laesst ein VERTAUSCHEN durch - und genau so entsteht der
     * Fehler, durch Abschreiben von einem Zweig zum naechsten. Ein Riegel, der
     * vom Loeschen einer Stadt an das Ansehen einer Liste rutscht, ist von einer
     * Zahl nicht zu unterscheiden. Gemessen: Zwei getauschte Riegel lassen
     * Anzahl UND Textmenge unveraendert.
     *
     * <p>Ein Weg OHNE Riegel steht hier nicht - und das ist die Gegenrichtung:
     * Kommt an einem Zweig ein Riegel dazu, wird diese Tafel rot. Wer ihn
     * eintraegt, hat damit entschieden, dass dieser Zweig ein eigenes Recht
     * braucht. Bei {@code /freistadt stadtrecht} ist die Entscheidung umgekehrt
     * gefallen: Der Riegel dort ist der BESITZ der Stadt, nicht ein Recht.
     *
     * <p>Welchen WERT der genannte Name hat, haelt 31ej; mit welchem
     * {@code default} dieser Wert angemeldet ist, 31ei.
     */
    private static final Map<String, String> RIEGEL_JE_BEFEHLSKLASSE =
            Map.ofEntries(
                Map.entry("AnfragenBefehle",
                        "tpaccept()>\"tpaccept\"=diesesIstEinSpieler();"
                                + " t"
                                + "pahere()>befehlsname=diesesIstEinSpieler(); "
                                + "tpdeny()>\"tpdeny\"=diesesIstEinSpieler()"),
                Map.entry("BerufeBefehle",
                        "beruf()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "beruf()>ARGUMENT>FAEHIGKEIT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_STUFE); "
                                + "beruf()>ARGUMENT>STUFE=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_STUFE); "
                                + "fertigkeiten()>FERTIGKEITEN=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("BlockBefehle",
                        "blockbuch()>\"blockbuch\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("BundBefehle",
                        "freimarken()>\"freimarken\">\"altfurt\"=darfVerw"
                                + "alten(); "
                                + "freimarken()>\"freimarken\">\"besitz\"=quelle -"
                                + "> q"
                                + "uelle.getSender().hasPermission(RECHT_BESITZ"
                                + "); "
                                + "freimarken()>\"freimarken\">\"boden\"=darfVerwalten(); "
                                // [27.12.2026] bugreport: nur die Konsole.
                                + "freimarken()>\"freimarken\">\"bugreport\"=quelle -> q"
                                + "uelle.getSender() instanceof ConsoleCommandSender; "
                                + "freimarken()>\"freimarken\">\"farben\"=darfVerwalten(); "
                                + "freimarken()>\"freimarken\">\"figuren\"=darfVerwalten(); "
                                + "freimarken()>\"freimarken\">\"freischaltung\"=quelle -> "
                                + "q"
                                + "uelle.getSender().hasPermission(RECHT_FREISCHALTUNG)"
                                + "; "
                                // [24.12.2026] geschenk: nur die Konsole.
                                + "freimarken()>\"freimarken\">\"geschenk\"=quelle -> q"
                                + "uelle.getSender() instanceof ConsoleCommandSender; "
                                // [R56 J56] ki-antwort: nur die Konsole, fuer jeden
                                // anderen Absender gibt es den Zweig nicht.
                                + "freimarken()>\"freimarken\">\"ki-antwort\"=quelle -> q"
                                + "uelle.getSender() instanceof ConsoleCommandSender; "
                                + "freimarken()>\"freimarken\">\"messstelle\"=darfV"
                                + "erwalten(); "
                                + "freimarken()>\"freimarken\">\"mitglied\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_FREISCHALTUNG); "
                                + "freimarken()>\"freimarken\">\"neuladen\"=darfVer"
                                + "walten(); "
                                + "freimarken()>\"freimarken\">\"parzelle\"=darfVer"
                                + "walten(); "
                                // R49 Bahn D: der Team-Zweig spawner, Recht wie boden.
                                + "freimarken()>\"freimarken\">\"spawner\"=darfVerwalten(); "
                                // F28: Vorgaben zeigen und bestaetigen, Recht wie neuladen.
                                + "freimarken()>\"freimarken\">\"vorgaben\"=darfVerwalten(); "
                                + "freimarken()>\"freimarken\">\"vorgenerieren\"=da"
                                + "rfVerwalten(); "
                                + "freimarken()>\"freimarken\">\"welt\"=darfVerwalt"
                                + "en(); "
                                + "freimarken()>waehrung.befehlswort()=quelle -"
                                + "> q"
                                + "uelle.getSender().hasPermission(RECHT_GELD); "
                                + "werkzeugbaum()>\"werkzeug\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_WERKZEUG)"),
                Map.entry("EinsichtBefehle",
                        "einsehen()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("FehlerBefehle",
                        "bugreport()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("FreistadtBefehle",
                        "freistadt()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "freistadt()>ARGUMENT>\"aufgeben\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_AUFGEB"
                                + "EN); "
                                + "freistadt()>ARGUMENT>\"gruenden\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_GRUEND"
                                + "EN); "
                                + "freistadt()>ARGUMENT>\"grundstueck\"=quelle -"
                                + "> q"
                                + "uelle.getSender().hasPermission(RECHT_GRUNDS"
                                + "TUECK); "
                                + "freistadt()>ARGUMENT>\"grundstueck\">\"kaufen\"="
                                + "quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_KAUFEN"
                                + "); "
                                + "freistadt()>ARGUMENT>\"kasse\">\"abheben\"=quell"
                                + "e -> q"
                                + "uelle.getSender().hasPermission(RECHT_KASSE)"
                                + "; "
                                + "freistadt()>ARGUMENT>\"raeumen\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_RAEUME"
                                + "N); "
                                + "freistadt()>ARGUMENT>\"rechte\">\"an\"=quelle -"
                                + "> q"
                                + "uelle.getSender().hasPermission(RECHT_RECHTE"
                                + "); "
                                + "freistadt()>ARGUMENT>\"rechte\">\"aus\"=quelle -"
                                + "> q"
                                + "uelle.getSender().hasPermission(RECHT_RECHTE"
                                + "); "
                                + "freistadt()>ARGUMENT>\"regeln\">\"loeschen\"=que"
                                + "lle -> q"
                                + "uelle.getSender().hasPermission(RECHT_REGELN"
                                + "); "
                                + "freistadt()>ARGUMENT>\"regeln\">ARGUMENT_TEXT="
                                + "quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_REGELN"
                                + ")"),
                Map.entry("HilfeBefehle",
                        "hilfe()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "wiki()>WIKI=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_WIKI)"),
                // Der Tipp und der eigene Stand am Recht fuer jeden; die Liste nennt jede
                // Station mit Ort, neu und Zuruecksetzen greifen in fremde Woche - alle drei
                // am eigenen Recht.
                Map.entry("JagdBefehle",
                        "jagd()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "jagd()>ARGUMENT>LISTE=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERWALTEN); "
                                + "jagd()>ARGUMENT>NEU=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERWALTEN); "
                                + "jagd()>ARGUMENT>ZURUECKSETZEN=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERWALTEN)"),
                Map.entry("LadenBefehle",
                        "laden()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "laden()>ARGUMENT>\"kuendigen\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_MIETEN"
                                + "); "
                                + "laden()>ARGUMENT>\"mieten\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_MIETEN"
                                + "); "
                                + "laden()>ARGUMENT>\"name\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_MIETEN"
                                + "); "
                                + "laden()>ARGUMENT>\"verlaengern\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_MIETEN"
                                + ")"),
                Map.entry("LotterieBefehle",
                        "lotterie()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("MarktBefehle",
                        "markt()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("MeldeBefehle",
                        "melden()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("MeldungBefehle",
                        "meldung()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("MenueBefehle",
                        "menu()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("ParzellenBefehle",
                        "mark()>\"mark\"=quelle -> q"
                                + "uelle.getExecutor() instanceof Player; "
                                + "parzelle()>\"parzelle\"=quelle -> q"
                                + "uelle.getExecutor() instanceof Player"),
                Map.entry("PortalBefehle",
                        "portal()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("RangBefehle",
                        "rang()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("RegelnBefehle",
                        "regeln()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("RueckrollBefehle",
                        "zurueck()>ZURUECK=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("RueckwegBefehle",
                        "zurueck()>\"zurueck\"=quelle -> q"
                                + "uelle.getExecutor() instanceof Player && q"
                                + "uelle.getSender().hasPermission(RECHT_ZURUEC"
                                + "K)"),
                Map.entry("ShopBefehle",
                        "shop()>\"shop\"=quelle -> q"
                                + "uelle.getExecutor() instanceof Player && q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "shop()>\"shop\">\"bund\"=quelle -> q"
                                + "uelle.getSender().hasPermission(Shopwache.RE"
                                + "CHT_BUNDSHOP); "
                                // /shop loesen [B43 Nacharbeit]: nur das Team
                                + "shop()>\"shop\">\"loesen\"=quelle -> q"
                                + "uelle.getSender().hasPermission(BundBefehle.RE"
                                + "CHT_VERWALTEN)"),
                Map.entry("SpielzeitBefehle",
                        "spielzeit()>\"spielzeit\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "spielzeit()>\"spielzeit\">\"spieler\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_ANDERE"
                                + ")"),
                // /steuer [07.12.2026]: EIN Riegel am Baum - jeder Zweig betrifft nur den,
                // der tippt, und seine eigenen Staedte.
                Map.entry("SteuerBefehle",
                        "steuer()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // /bankfach [07.12.2026, C3]: EIN Riegel am Baum - jeder Zweig betrifft nur
                // die eigenen Faecher.
                Map.entry("BankfachBefehle",
                        "bankfach()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // /bundesprojekt [07.12.2026]: EIN Riegel am Baum - jeder Zweig verwaltet
                // (und schliessen bucht Geld zurueck), darum nur Betreiber/op.
                Map.entry("SpendenBefehle",
                        "bundesprojekt()>\"bundesprojekt\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERWALTEN); "
                                + "spenden()>\"spenden\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // /schmied [07.12.2026, C2]: EIN Riegel am Baum, fuer jeden.
                Map.entry("SchmiedBefehle",
                        "schmied()>\"schmied\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("StrafBefehle",
                        "bannliste()>ARGUMENT_BANNLISTE=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_BANNLI"
                                + "STE); "
                                + "strafe()>ARGUMENT=quelle -> d"
                                + "arfUeberhaupt(quelle.getSender()); "
                                + "strafe()>ARGUMENT>AUFHEBEN=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHTE.aufhe"
                                + "ben()); "
                                + "zweigFuer()>art.kuerzel()=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHTE.fuer("
                                + "art))"),
                Map.entry("TeamBefehle",
                        "team()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "team()>ARGUMENT>GIB=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERGEB"
                                + "EN); "
                                + "team()>ARGUMENT>NIMM=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERGEB"
                                + "EN)"),
                Map.entry("VerknuepfBefehle",
                        "verknuepfen()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("GutscheinBefehle",
                        "gutschein()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // Die Liste nennt jedes Versteck, das Zuruecksetzen laesst jeden Fund
                // erneut zahlen - beide am eigenen Recht.
                Map.entry("FundBefehle",
                        "funde()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "funde()>ARGUMENT>LISTE=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERWALTEN); "
                                + "funde()>ARGUMENT>ZURUECKSETZEN=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERWALTEN)"),
                // /rundgang [05.12.2026]: EIN Riegel am Baum - jeder Zweig betrifft nur den,
                // der tippt.
                Map.entry("RundgangBefehle",
                        "rundgang()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // Das Zuruecksetzen laesst das erste Ziel erneut zahlen - am eigenen Recht.
                Map.entry("RennBefehle",
                        "rennen()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "rennen()>ARGUMENT>ZURUECKSETZEN=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERWALTEN)"),
                // Ohne Recht, wie /mark: Den Handel beschraenkt nichts (Plan 7.1).
                Map.entry("HandelBefehle",
                        "handel()>\"handel\"=quelle -> q"
                                + "uelle.getExecutor() instanceof Player"),
                // 07.12.2026: /zuhause - EIN Riegel an der Wurzel, wie /warp.
                Map.entry("HeimatBefehle",
                        "zuhause()>\"zuhause\"=quelle -> q"
                                + "uelle.getExecutor() instanceof Player && q"
                                + "uelle.getSender().hasPermission(RECHT"
                                + ")"),
                Map.entry("WarpBefehle",
                        "warp()>\"warp\"=quelle -> q"
                                + "uelle.getExecutor() instanceof Player && q"
                                + "uelle.getSender().hasPermission(RECHT_REISEN"
                                + ")"),
                // /weg [06.12.2026]: EIN Riegel am Baum - jeder Zweig betrifft nur den, der
                // tippt.
                Map.entry("WegBefehle",
                        "weg()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // /werbung [07.12.2026, C4]: der Riegel am Baum fuer jeden, das Entfernen
                // am eigenen Recht des Teams.
                Map.entry("WerbungBefehle",
                        "werbung()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "werbung()>ARGUMENT>ENTFERNEN=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_VERWALTEN)"),
                Map.entry("WerderBefehle",
                        "werder()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "werder()>ARGUMENT>ARGUMENT_HAFEN>\"nehmen\"=qu"
                                + "elle -> q"
                                + "uelle.getSender().hasPermission(RECHT_NEHMEN"
                                + "); "
                                // [R61b] Der zufaellige Kauf unter demselben Recht.
                                + "werder()>ARGUMENT>Grundwahl.ZUFALL=qu"
                                + "elle -> q"
                                + "uelle.getSender().hasPermission(RECHT_NEHMEN"
                                + ")"),
                Map.entry("ChronikBefehle",
                        "chronik()>\"chronik\"=quelle -> q"
                                + "uelle.getSender().hasPermission(BundBefehle.RECHT_VERWALTEN)"),
                Map.entry("TerminBefehle",
                        "termine()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "termine()>ARGUMENT>\"absagen\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_LEITEN); "
                                + "termine()>ARGUMENT>\"beschreiben\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_LEITEN); "
                                + "termine()>ARGUMENT>\"dauer\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_LEITEN); "
                                + "termine()>ARGUMENT>\"entfernen\"=quelle -> q"
                                + "uelle.getSender().hasPermission(BundBefehle.RECHT_VERWALTEN); "
                                + "termine()>ARGUMENT>\"neu\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_LEITEN); "
                                + "termine()>ARGUMENT>\"preis\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_PREIS); "
                                + "termine()>ARGUMENT>\"verschieben\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_LEITEN)"),
                Map.entry("WettbewerbBefehle",
                        "wettbewerb()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // /auftrag [A14]: requires nur fuer Vorschlaege; die Frage stellt alsTeam.
                Map.entry("AuftragBefehle",
                        "auftrag()>\"auftrag\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // /lockmittel [Q45 G3]: ein Riegel am Baum, fuer jeden (default true).
                Map.entry("LockmittelBefehle",
                        "lockmittel()>\"lockmittel\"=q -> q.getExecutor() instanceof Player && q"
                                + ".getSender().hasPermission(RECHT)"),
                // /ueberfall [R49b G49b]: ein Riegel am Baum, fuer jeden (default true).
                Map.entry("UeberfallBefehle",
                        "ueberfall()>\"ueberfall\"=q -> q.getExecutor() instanceof Player && q"
                                + ".getSender().hasPermission(RECHT)"),
                // /frage [R56 J56]: ein Riegel am Baum, fuer jeden (default true).
                Map.entry("KiFrageBefehle",
                        "frage()>NAME=q -> q.getExecutor() instanceof Player && q"
                                + ".getSender().hasPermission(RECHT)"),
                // /vorrat [A31]: ein Riegel am Baum, fuer jeden (default true).
                Map.entry("VorratBefehle",
                        "vorrat()>\"vorrat\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // /auktion [H44b]: ein Riegel am Baum, fuer jeden (default true).
                Map.entry("AuktionBefehle",
                        "auktion()>\"auktion\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // /buendnis [A39]: ein Riegel am Baum, fuer jeden (default true).
                Map.entry("BuendnisBefehle",
                        "buendnis()>\"buendnis\"=q -> q.getExecutor() instanceof Player && q"
                                + ".getSender().hasPermission(RECHT)"),
                // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
                // /haus [08.12.2026, B2]: der Riegel am Baum und ein zweiter an RAEUMEN -
                // nur das Team raeumt.
                Map.entry("HausBefehle",
                        "haus()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "haus()>ARGUMENT>RAEUMEN=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_RAEUMEN)"),
                Map.entry("HeiratBefehle",
                        "heirat()>\"heirat\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
                Map.entry("PferdBefehle",
                        "pferd()>\"pferd\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                Map.entry("MitgliedBefehle",
                        "mitglied()>\"mitglied\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
                // [D40] /zweitkonten SPIELER - nur das Team.
                Map.entry("ZweitkontenBefehle",
                        "zweitkonten()>\"zweitkonten\"=quelle -> q"
                                + "uelle.getSender().hasPermission(Zweitkontenwache.RECHT)"),
                // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
                // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
                // [V45] /hochwald: ein Riegel am Wurzelknoten.
                Map.entry("HochwaldBefehle",
                        "hochwald()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT)"),
                // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
                Map.entry("WolkeBefehle",
                        "wolke()>ARGUMENT=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT); "
                                + "wolke()>ARGUMENT>\"nehmen\"=quelle -> q"
                                + "uelle.getSender().hasPermission(RECHT_NEHMEN"
                                + ")"));

    @Test
    @DisplayName("31eh - jeder Rechteriegel haengt am Weg, an dem er haengen soll")
    void jederRechteriegelHaengtAnSeinemWeg() {
        var gefunden = new TreeMap<String, String>();
        int riegel = 0;
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString().replace(".java", "");
            if (!name.endsWith("Befehle")) {
                continue;
            }
            var paare = new TreeSet<String>();
            for (String[] eintrag : befehlsernte(Quellen.text(datei))) {
                if (eintrag[1] != null) {
                    paare.add(eintrag[0] + "=" + eintrag[1]);
                    riegel++;
                }
            }
            gefunden.put(name, String.join("; ", paare));
        }
        // DER BLINDHEITSRIEGEL - siehe 31eg.
        assertTrue(riegel >= 50,
                "nur " + riegel + " Rechteriegel in " + gefunden.size()
                        + " Befehlsklassen gefunden - dann liest diese Tafel die"
                        + " Baeume nicht mehr, und sie ist gruen, ohne etwas"
                        + " geprueft zu haben");
        assertEquals(new TreeSet<>(RIEGEL_JE_BEFEHLSKLASSE.keySet()),
                new TreeSet<>(gefunden.keySet()),
                "Es gibt eine Befehlsklasse mehr oder weniger als in dieser"
                        + " Tafel - siehe 31eg, dort steht dasselbe.");
        var anders = new TreeMap<String, String>();
        for (var eintrag : gefunden.entrySet()) {
            String erwartet = RIEGEL_JE_BEFEHLSKLASSE.get(eintrag.getKey());
            if (!eintrag.getValue().equals(erwartet)) {
                anders.put(eintrag.getKey(), "erwartet [" + erwartet + "] gefunden ["
                        + eintrag.getValue() + "]");
            }
        }
        assertEquals(Map.of(), anders,
                "Die Rechteriegel dieser Klassen haengen anders als in der Tafel."
                        + " Ist einer WEGGEFALLEN, darf den Zweig jeder benutzen -"
                        + " bei /freistadt raeumen heisst das: jeder loescht jede"
                        + " Stadt. Ist einer VERTAUSCHT, schuetzt er den falschen"
                        + " Zweig. Ist einer DAZUGEKOMMEN, gehoert er hier"
                        + " eingetragen: " + anders);
    }

    /**
     * Welchen WERT jede Rechtekonstante der Befehlsklassen traegt.
     *
     * <p><b>Das fehlende Glied der Kette</b>, gefunden am 27.11.2026, als vier
     * Leser die drei Tafeln daneben angriffen: 31eh haelt den NAMEN
     * {@code RECHT_RAEUMEN}, 31ei den WERT
     * {@code freimarken.freistadt.raeumen=op}, und 31al, dass dieser Wert in der
     * {@code plugin.yml} steht. Dass der NAME diesen WERT hat, hielt nichts.
     *
     * <p>Setzt man {@code RECHT_RAEUMEN} auf {@code \"freimarken.freistadt\"} -
     * ein Recht, das es gibt und das auf {@code default: true} steht -, dann
     * bleiben 31eh und 31ei gruen, und jeder Spieler raeumt jede Stadt. Eine
     * Zeile, ein Wort darin.
     *
     * <p><b>GEMESSEN am 27.11.2026, und es berichtigt die erste Einschaetzung:</b>
     * 31al wird dabei MIT rot - aber nur, weil der alte Wert damit seinen letzten
     * Leser verliert und als angemeldetes Recht ohne Grund dasteht. Bleibt
     * irgendwo ein zweiter Leser des alten Wertes, ist 31al gruen. Diese Tafel
     * haelt die Zuordnung SELBST und haengt nicht daran, ob ein Wert noch
     * woanders vorkommt.
     *
     * <p>Gelesen werden die Deklarationen {@code static final String RECHT...}
     * der Befehlsklassen. Ein Alias ohne eigene Zeichenkette
     * ({@code RECHT_REGELN = RECHT_RECHTE}) steht hier nicht - er hat keinen
     * eigenen Wert, und 31eh haelt den Namen, der im Riegel steht.
     */
    private static final List<String> WERT_JE_RECHTEKONSTANTE = List.of(
            "AnfragenBefehle.RECHT_TPA=freimarken.tpa",
            "BankfachBefehle.RECHT=freimarken.bankfach",
            "BerufeBefehle.RECHT=freimarken.beruf",
            "BerufeBefehle.RECHT_SPEZIALISIERUNG=freimarken.beruf.spezialisierung",
            "BerufeBefehle.RECHT_STUFE=freimarken.beruf.stufe",
            "BlockBefehle.RECHT=freimarken.blockbuch",
            "BundBefehle.RECHT_BESITZ=freimarken.besitz",
            // Plan 12b.7: op, und der Zweig nimmt zusaetzlich nur die Konsole an.
            "BundBefehle.RECHT_FREISCHALTUNG=freimarken.freischaltung",
            "BundBefehle.RECHT_GELD=freimarken.geld",
            "BundBefehle.RECHT_VERWALTEN=freimarken.verwalten",
            // F5: op - Spezialwerkzeuge ohne Geld geben oder ersetzen.
            "BundBefehle.RECHT_WERKZEUG=freimarken.werkzeug.verwalten",
            "EinsichtBefehle.RECHT=freimarken.einsehen",
            "FehlerBefehle.RECHT=freimarken.bugreport",
            "FreistadtBefehle.RECHT=freimarken.freistadt",
            "FreistadtBefehle.RECHT_AUFGEBEN=freimarken.freistadt.aufgeben",
            "FreistadtBefehle.RECHT_GRUENDEN=freimarken.freistadt.gruenden",
            "FreistadtBefehle.RECHT_GRUNDSTUECK=freimarken.freistadt.grundstueck",
            "FreistadtBefehle.RECHT_KASSE=freimarken.freistadt.kasse",
            "FreistadtBefehle.RECHT_KAUFEN=freimarken.freistadt.kaufen",
            "FreistadtBefehle.RECHT_RAEUMEN=freimarken.freistadt.raeumen",
            "FreistadtBefehle.RECHT_RECHTE=freimarken.freistadt.rechte",
            "FundBefehle.RECHT=freimarken.funde",
            "FundBefehle.RECHT_VERWALTEN=freimarken.funde.verwalten",
            "GutscheinBefehle.RECHT=freimarken.gutschein",
            "HeimatBefehle.RECHT=freimarken.zuhause",
            "HilfeBefehle.RECHT=freimarken.hilfe",
            "HilfeBefehle.RECHT_WIKI=freimarken.wiki",
            "JagdBefehle.RECHT=freimarken.jagd",
            "JagdBefehle.RECHT_VERWALTEN=freimarken.jagd.verwalten",
            "LadenBefehle.RECHT=freimarken.laden",
            "LadenBefehle.RECHT_MIETEN=freimarken.laden.mieten",
            "LotterieBefehle.RECHT=freimarken.lotterie",
            "MarktBefehle.RECHT=freimarken.markt",
            "MeldeBefehle.RECHT=freimarken.melden",
            "MeldungBefehle.RECHT=freimarken.meldungen",
            "MenueBefehle.RECHT=freimarken.menu",
            "PortalBefehle.RECHT=freimarken.portal",
            "RangBefehle.RECHT=freimarken.rang",
            "RegelnBefehle.RECHT=freimarken.regeln",
            "RennBefehle.RECHT=freimarken.rennen",
            "RennBefehle.RECHT_VERWALTEN=freimarken.rennen.verwalten",
            "RueckrollBefehle.RECHT=freimarken.blockbuch.zurueck",
            "RueckwegBefehle.RECHT_ZURUECK=freimarken.zurueck",
            "RundgangBefehle.RECHT=freimarken.rundgang",
            "SchmiedBefehle.RECHT=freimarken.schmied",
            "ShopBefehle.RECHT=freimarken.shop",
            "SpendenBefehle.RECHT=freimarken.spenden",
            "SpendenBefehle.RECHT_VERWALTEN=freimarken.bundesprojekt.verwalten",
            "SpielzeitBefehle.RECHT=freimarken.spielzeit",
            "SpielzeitBefehle.RECHT_ANDERE=freimarken.spielzeit.andere",
            "SteuerBefehle.RECHT=freimarken.steuer",
            "StrafBefehle.RECHT_BANNLISTE=freimarken.bannliste",
            "TeamBefehle.RECHT=freimarken.team",
            "TeamBefehle.RECHT_VERGEBEN=freimarken.team.vergeben",
            "TerminBefehle.RECHT=freimarken.termine",
            "TerminBefehle.RECHT_LEITEN=freimarken.termine.leiten",
            "TerminBefehle.RECHT_PREIS=freimarken.termine.preis",
            "VerknuepfBefehle.RECHT=freimarken.verknuepfen",
            "WarpBefehle.RECHT_REISEN=freimarken.reisen",
            "WegBefehle.RECHT=freimarken.weg",
            "WerbungBefehle.RECHT=freimarken.werbung",
            "WerbungBefehle.RECHT_VERWALTEN=freimarken.werbung.verwalten",
            "WerderBefehle.RECHT=freimarken.werder",
            "WerderBefehle.RECHT_NEHMEN=freimarken.werder.nehmen",
            "WettbewerbBefehle.RECHT=freimarken.wettbewerb",
            "WolkeBefehle.RECHT=freimarken.wolke",
            "AuftragBefehle.RECHT=freimarken.auftrag.schlichten",
            "AuktionBefehle.RECHT=freimarken.auktion.nutzen",
            "VorratBefehle.RECHT=freimarken.vorrat.nutzen",
            "LockmittelBefehle.RECHT=freimarken.lockmittel",
            "UeberfallBefehle.RECHT=freimarken.ueberfall",
            "KiFrageBefehle.RECHT=freimarken.frage", // [R56 J56]
            "BuendnisBefehle.RECHT=freimarken.buendnis",
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            "HausBefehle.RECHT=freimarken.haus",
            "HausBefehle.RECHT_RAEUMEN=freimarken.haus.raeumen",
            "HeiratBefehle.RECHT=freimarken.heirat",
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            "PferdBefehle.RECHT=freimarken.pferd",
            "MitgliedBefehle.RECHT=freimarken.mitglied",
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            "HochwaldBefehle.RECHT=freimarken.hochwald",
            // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
            "WolkeBefehle.RECHT_NEHMEN=freimarken.wolke.nehmen");

    @Test
    @DisplayName("31ej - jede Rechtekonstante traegt den Wert, der gewollt ist")
    void jedeRechtekonstanteTraegtIhrenWert() {
        var gefunden = new ArrayList<String>();
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString().replace(".java", "");
            if (!name.endsWith("Befehle")) {
                continue;
            }
            for (String zeile : Quellen.text(datei).split("\n", -1)) {
                String g = zeile.strip();
                if (g.startsWith("static final String RECHT") && g.contains("= \"")
                        && g.endsWith("\";")) {
                    String links = g.split("=")[0].strip();
                    String[] teile = links.split("\\s+");
                    String wert = g.substring(g.indexOf("= \"") + 3,
                            g.length() - 2);
                    gefunden.add(name + "." + teile[teile.length - 1] + "="
                            + wert);
                }
            }
        }
        java.util.Collections.sort(gefunden);
        // DER BLINDHEITSRIEGEL - siehe 31eg.
        assertTrue(gefunden.size() >= 35,
                "nur " + gefunden.size() + " Rechtekonstanten gefunden - dann liest"
                        + " diese Tafel die Befehlsklassen nicht mehr: " + gefunden);
        assertEquals(WERT_JE_RECHTEKONSTANTE.stream().sorted().toList(), gefunden,
                "Eine Rechtekonstante traegt einen anderen Wert als in dieser"
                        + " Tafel. Zeigt sie auf ein Recht mit einem schwaecheren"
                        + " default, ist der Zweig offen - und 31eh und 31ei"
                        + " bleiben dabei gruen, denn der NAME im Riegel aendert"
                        + " sich nicht und der default des alten Rechts auch nicht.");
    }

    /**
     * Mit welchem {@code default} jedes Recht in der {@code plugin.yml} steht.
     *
     * <p><b>Die letzte Schicht der Kette, und die gefaehrlichste.</b> Fuenf
     * Tafeln halten zusammen, dass ein Recht wirkt:
     *
     * <ul>
     *   <li>31al - jedes Recht aus dem Programm steht in der Datei
     *   <li>31cy - jedes Recht, das eine Datei nennt, gibt es auch
     *   <li>31eg - welche WEGE es gibt
     *   <li>31eh - welcher Weg welchen Riegel traegt
     *   <li>31ej - welchen WERT der Name im Riegel hat
     *   <li>31ei - mit welchem DEFAULT dieser Wert angemeldet ist (diese)
     * </ul>
     *
     * <p>Ohne die letzte ist die Kette offen: {@code op} zu {@code true} an
     * {@code freimarken.freistadt.raeumen} ist EIN WORT in einer YAML-Datei. Der
     * Riegel bleibt stehen, 31al bleibt gruen, 31eh bleibt gruen - und jeder
     * Spieler loescht jede Stadt, fuer die ein anderer 400.000 Mark gezahlt hat.
     *
     * <p>Dass es kein Spieltest findet, steht schon an 31al: Jeder lief mit einem
     * Operator, und fuer den verhaelt sich {@code true} genau wie {@code op}.
     *
     * <p><b>JEDER Schluessel oberster Ebene</b>, nicht nur die mit
     * {@code freimarken} davor. 31al liest nur {@code freimarken.}-Zeilen; ein
     * Sammelrecht mit einem fremden Namen und {@code default: true} waere fuer
     * sie unsichtbar - und koennte ueber {@code children} jedes andere mitziehen.
     *
     * <p>Daneben haelt die Probe, dass es KEINE {@code children}-Zeile gibt. Die
     * Entscheidung dagegen steht woertlich in der Datei selbst: ein einzelner
     * waere eine zweite Art, Rechte zu verknuepfen, sichtbar nur dort und
     * unsichtbar in jeder Rollenliste. Bisher war das eine Zusage im Kommentar.
     */
    private static final List<String> DEFAULT_JE_RECHT = List.of(
            "freimarken.bankfach=true",
            "freimarken.bannliste=true",
            "freimarken.bauen.ueberall=op",
            "freimarken.beruf.spezialisierung=op",
            "freimarken.beruf.stufe=true",
            "freimarken.beruf=true",
            // [27.12.2026] Fehler melden darf jeder.
            "freimarken.bugreport=true",
            "freimarken.besitz=op",
            "freimarken.blockbuch.zurueck=op",
            "freimarken.blockbuch=op",
            // 07.12.2026: Bundesprojekte verwalten (mit Rueckzahlung) nur Betreiber/op [Nutzer].
            "freimarken.bundesprojekt.verwalten=op",
            "freimarken.einsehen=op",
            // Plan 12b.7: op - der Manager sendet von der Konsole, und die Konsole
            // hat jedes Recht. Im Spiel sagt der Zweig ohnehin jedem ab.
            "freimarken.freischaltung=op",
            "freimarken.freistadt.aufgeben=true",
            "freimarken.freistadt.gruenden=true",
            "freimarken.freistadt.grundstueck=true",
            "freimarken.freistadt.kasse=true",
            "freimarken.freistadt.kaufen=true",
            "freimarken.freistadt.raeumen=op",
            "freimarken.freistadt.rechte=true",
            "freimarken.freistadt=true",
            // 05.12.2026: den eigenen Stand sieht jeder (nur Zahlen, kein Ort); die Liste
            // mit jedem Versteck und das Zuruecksetzen nur das Team.
            "freimarken.funde.verwalten=op",
            "freimarken.funde=true",
            "freimarken.geld=op",
            // Plan 12b.7: true mit Absicht - wer einen Gutschein geschenkt bekommt,
            // hat mit dem Shop nichts zu tun, und der Code betrifft nur das eigene
            // Konto.
            "freimarken.gutschein=true",
            "freimarken.hilfe=true",
            // 10.12.2026, F32: /wiki fuer jeden.
            "freimarken.wiki=true",
            // 06.12.2026: Stand und Tipp darf jeder; Liste, neue Woche und Zuruecksetzen
            // nur das Team.
            "freimarken.jagd.verwalten=op",
            "freimarken.jagd=true",
            "freimarken.laden.mieten=true",
            "freimarken.laden=true",
            "freimarken.lotterie=true",
            "freimarken.markt=true",
            "freimarken.melden=true",
            "freimarken.meldungen=op",
            "freimarken.menu=true",
            "freimarken.portal=op",
            "freimarken.rang=true",
            "freimarken.regeln=true",
            "freimarken.reisekosten.frei=op",
            "freimarken.reisen=true",
            // 05.12.2026: fahren, Bestzeiten und anmelden darf jeder; das Zuruecksetzen
            // (danach zahlt das erste Ziel erneut) nur das Team.
            "freimarken.rennen.verwalten=op",
            "freimarken.rennen=true",
            // 05.12.2026: der eigene Rundgang - jeder Zweig betrifft nur den, der tippt.
            "freimarken.rundgang=true",
            // 07.12.2026: Reparatur gibt es nur noch beim Schmied - fuer jeden.
            "freimarken.schmied=true",
            "freimarken.shop.bund=op",
            "freimarken.shop=true",
            "freimarken.sofort=op",
            "freimarken.spawnpunkt.setzen=op",
            // 07.12.2026: Spenden fuer Bundesprojekte darf jeder.
            "freimarken.spenden=true",
            "freimarken.spielmodus.frei=op",
            "freimarken.spielzeit.andere=op",
            "freimarken.spielzeit=true",
            "freimarken.steuer=true",
            "freimarken.strafen.aufheben=op",
            "freimarken.strafen.bann=op",
            "freimarken.strafen.dauerhaft=op",
            "freimarken.strafen.rauswurf=op",
            "freimarken.strafen.stumm=op",
            "freimarken.strafen.team=op",
            "freimarken.team.vergeben=op",
            "freimarken.team=op",
            "freimarken.termine.leiten=op",
            "freimarken.termine.preis=op",
            "freimarken.termine=true",
            "freimarken.tpa=true",
            // Schritt 17: true mit Absicht - die Spielerseite ist fuer jeden Spieler,
            // und der Code betrifft nur das eigene Konto.
            "freimarken.verknuepfen=true",
            "freimarken.verwalten=op",
            "freimarken.weg=true",
            "freimarken.werbung.verwalten=op",
            "freimarken.werbung=true",
            "freimarken.werder.nehmen=true",
            "freimarken.werder=true",
            "freimarken.werkzeug.verwalten=op",
            "freimarken.wettbewerb=true",
            "freimarken.wolke.nehmen=true",
            "freimarken.wolke=true",
            "freimarken.zuhause=true",
            "freimarken.wappen=true",
            "freimarken.auftrag=true",
            "freimarken.auktion.nutzen=true",
            "freimarken.auftrag.schlichten=op",
            "freimarken.vorrat.nutzen=true",
            "freimarken.lockmittel=true",
            "freimarken.ueberfall=true",
            // [R56 J56] /frage fuer jeden; der Schalter ki_assistent.an ist ab Werk aus.
            "freimarken.frage=true",
            "freimarken.buendnis=true",
            // Drachenfluege [E40, Merge 40]: jeder darf fliegen (Freischaltung und Preis
            // regeln den Zugang).
            "freimarken.drachenflug=true",
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            "freimarken.haus.raeumen=op",
            "freimarken.haus=true",
            "freimarken.heirat=true",
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            "freimarken.pferd=true",
            "freimarken.mitglied=true",
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            "freimarken.gedenken.verwalten=op",
            // [D40] Zweitkonten: nur das Team.
            "freimarken.zweitkonten=op",
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            "freimarken.hochwald=true",
            // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
            "freimarken.zurueck=true");

    @Test
    @DisplayName("31ei - jedes Recht steht mit dem default da, der gewollt ist")
    void jedesRechtStehtMitSeinemDefaultDa() {
        var gefunden = new ArrayList<String>();
        int kinder = 0;
        String jetzt = null;
        for (String zeile : ausgelieferte("plugin.yml").split("\n", -1)) {
            String g = zeile.strip();
            if (g.startsWith("#")) {
                continue;
            }
            if (zeile.startsWith("  ") && !zeile.startsWith("   ")
                    && g.endsWith(":")) {
                jetzt = g.substring(0, g.length() - 1);
                gefunden.add(jetzt + "=OHNE default-Zeile");
            } else if (jetzt != null && g.startsWith("default:")) {
                // NUR die erste default-Zeile je Recht.
                int wo = gefunden.size() - 1;
                if (gefunden.get(wo).endsWith("=OHNE default-Zeile")) {
                    gefunden.set(wo, jetzt + "="
                            + g.substring("default:".length()).strip());
                }
            } else if (g.startsWith("children:")) {
                kinder++;
            }
        }
        java.util.Collections.sort(gefunden);
        // DER BLINDHEITSRIEGEL - siehe 31eg.
        assertTrue(gefunden.size() >= 40,
                "nur " + gefunden.size() + " Rechte in der plugin.yml gelesen -"
                        + " dann liest diese Tafel die Datei nicht mehr, und sie"
                        + " ist gruen, ohne etwas geprueft zu haben: " + gefunden);
        assertEquals(0, kinder,
                "Die plugin.yml hat einen children-Eintrag. Ein Recht mit"
                        + " default: true zieht damit jedes Kind mit, auch eines,"
                        + " das selbst auf op steht - und keine andere Tafel sieht"
                        + " die eingerueckte Zeile. Die Entscheidung dagegen steht"
                        + " woertlich in der Datei: ein einzelner waere eine zweite"
                        + " Art, Rechte zu verknuepfen, unsichtbar in jeder"
                        + " Rollenliste und in jedem Manager-Formular.");
        assertEquals(DEFAULT_JE_RECHT.stream().sorted().toList(), gefunden,
                "Der default eines Rechts ist ein anderer als in dieser Tafel."
                        + " Von op auf true heisst: JEDER darf, was bisher nur ein"
                        + " Operator durfte - bei freimarken.freistadt.raeumen"
                        + " loescht dann jeder Spieler jede Stadt. Und ein Recht"
                        + " OHNE default-Zeile ist stumm op, auch wenn die Datei"
                        + " etwas anderes nahelegt. Gewollt? Dann hier eintragen.");
    }

    /**
     * Welche Befehlsbaeume angemeldet werden - und dass es keinen zweiten Weg gibt.
     *
     * <p><b>Der Angriff, der diese Tafel noetig macht</b> (27.11.2026): Man
     * registriert einen neuen Wurzelbefehl, der mit {@code .redirect(} in den
     * Knoten {@code raeumen} zeigt. Brigadier prueft beim Folgen einer Umleitung
     * das {@code requires} des Ziels NICHT - der Riegel wird uebersprungen. Und
     * die Aenderung lebt in {@code FreimarkenPlugin.java}, einer Datei, die 31eg
     * und 31eh nicht lesen: Sie filtern auf {@code *Befehle}.
     *
     * <p>Darum zwei Zusagen an einer Stelle, und sie sind NICHT dasselbe: Die
     * eine zaehlt Umleitungen in ALLEN Quellen (eine innerhalb einer
     * Befehlsklasse aenderte die Anmeldeliste nicht), die andere haelt die Liste
     * der angemeldeten Baeume (eine neue Anmeldung ohne Umleitung aenderte die
     * Zahl nicht).
     *
     * <p>Dazu die Liste der angemeldeten Baeume. <b>GEMESSEN am 27.11.2026, und es
     * berichtigt die erste Einschaetzung:</b> Faellt eine Anmeldung weg, wird
     * {@code HilfeplanTest} 4 MIT rot - jene Probe haelt, dass jede Beschreibung
     * in einem {@code register}-Aufruf benutzt wird, und jeder Baum hier wird mit
     * einer angemeldet. Was sie NICHT haelt, ist die andere Richtung: eine
     * Anmeldung, die DAZUkommt. Genau die braucht der Angriff oben, und genau die
     * haelt diese Liste.
     */
    private static final List<String> ANGEMELDETE_BAEUME = List.of(
            "bankfach()",
            "bannliste()",
            "beruf()",
            "buendnis()",
            "bugreport()",
            "bundesprojekt()",
            "einsehen()",
            "fertigkeiten()",
            "freimarken()",
            "freistadt()",
            "funde()",
            "gutschein()",
            "handel()",
            "hilfe()",
            "jagd()",
            "laden()",
            "lockmittel()",
            "lotterie()",
            "mark()",
            "markt()",
            "melden()",
            "meldung()",
            "menu()",
            "parzelle()",
            "portal()",
            "rang()",
            "regeln()",
            "rennen()",
            "rundgang()",
            "schmied()",
            "shop()",
            "spenden()",
            "steuer()",
            "strafe()",
            "team()",
            "termine()",
            "ueberfall()",
            "frage()", // [R56 J56]
            "tpa()",
            "tpaccept()",
            "tpahere()",
            "tpdeny()",
            "verknuepfen()",
            "warp()",
            "weg()",
            "werbung()",
            "wiki()",
            "werder()",
            "wettbewerb()",
            "wolke()",
            "zuhause()",
            "auftrag()",
            "auktion()",
            "vorrat()",
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            "haus()",
            "heirat()",
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            "pferd()",
            "mitglied()",
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // [D40] /zweitkonten.
            "zweitkonten()",
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            "hochwald()",
            // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
            "zurueck()");

    @Test
    @DisplayName("31em - Freischaltung und /gutschein haengen an der Ablage beider Betriebsarten und an der EINEN Goldkasse")
    void freischaltungVerdrahtet() {
        // DIESELBE GESTALT WIE 31ct und 31cv, fuer den Shop ohne Abo [Plan 12b.7]. Jede
        // Zeile ist von aussen unsichtbar, wenn sie fehlt:
        //
        // 1. OHNE DIE ABLAGE IM FLUECHTIGEN ZWEIG ist freischaltablage dort null - die
        //    Anmeldung von /gutschein faellt dann still weg (sie fragt auf null), und
        //    der Freischaltzweig stuerzt beim ersten Befehl des Managers ab.
        // 2. OHNE DIE MARIADB-FASSUNG liest der Manager seinen Beleg nie - er
        //    wiederholt den Befehl jeden Takt, und jedes Mal prallt er am Beleg im
        //    Speicher ab.
        // 3. DIE GOLDKASSE: Der Parametertyp verhindert die Markkasse, aber nicht eine
        //    zweite Goldkasse. Eine eigene waere ein zweites Konto in derselben Waehrung
        //    - der Spieler loeste ein und faende die Goldmark im Muenzhaus nicht.
        String plugin = plugintext();

        assertTrue(plugin.contains("freischaltablage = new SpeicherFreischaltungen();"),
                "ohne Datenbank gibt es keine Ablage der Freischaltungen");
        assertTrue(plugin.contains("freischaltablage = new MariaFreischaltungen(datenbank);"),
                "mit Datenbank liegt die Ablage nicht in MariaDB - der Manager saehe"
                        + " keinen Beleg");
        assertTrue(plugin.contains("new GutscheinBefehle(freischaltablage, goldkasse,"
                        + " sprache,"),
                "/gutschein steht nicht auf der Ablage und der Goldkasse des Plugins");
        assertTrue(plugin.contains("Freischaltung.gold(freischaltablage, goldkasse, zug,"),
                "die Freischaltung von Gold steht nicht auf der Ablage und der Goldkasse"
                        + " des Plugins");
        assertTrue(plugin.contains("Freischaltung.gutschein(freischaltablage,"),
                "die Freischaltung eines Gutscheins legt ihn nicht in der Ablage an, aus"
                        + " der /gutschein liest");
    }

    @Test
    @DisplayName("31en - der Befehlsfilter haengt in onEnable an der Wurzel und geht in onDisable wieder ab")
    void befehlsfilterVerdrahtet() {
        // REGEL OHNE ANSCHLUSS [Plan 12b.7, Reparatur R2]: Befehlszeile und Befehlsfilter
        // sind mit eigenen Proben gruen - und wirkungslos, wenn onEnable den Filter nie
        // anhaengt. Dann steht jeder Gutscheincode wieder im Klartext in latest.log und
        // in der Konsole des Managers, und keine Probe ohne Server merkt es. Fehlt das
        // Abnehmen, haengt nach jedem Neuladen ein Filter mehr an der Wurzel, und zwar
        // einer aus einem geschlossenen Klassenlader.
        //
        // Der Koerper endet an der schliessenden Klammer auf vier Leerzeichen - der des
        // Mitglieds, nicht an der ersten Klammer eines Zweigs darin.
        String plugin = plugintext();
        String start = koerper(plugin, "public void onEnable()");
        String ende = koerper(plugin, "public void onDisable()");
        assertTrue(start.contains("befehlsfilter = Befehlsfilter.haengeAn("),
                "onEnable haengt den Befehlsfilter nicht an - Paper schreibt jeden"
                        + " Gutscheincode im Klartext ins Protokoll");
        assertTrue(ende.contains("befehlsfilter.nimmAb();"),
                "onDisable nimmt den Befehlsfilter nicht ab - nach einem Neuladen haengen"
                        + " zwei an der Wurzel, einer davon aus dem alten Klassenlader");
    }

    @Test
    @DisplayName("31eo - der Freischaltzweig faengt um die Regel auch LinkageError")
    void freischaltzweigFaengtLinkageError() {
        // OHNE SERVER NICHT ZU BETRETEN [Punkt 29 der Shop-Sichtung]: Der Zweig steht in
        // FreimarkenPlugin. Freischaltung und Gutscheinregel fangen nach dem Beleg
        // beziehungsweise dem Griff auch einen LinkageError (FreischaltungTest 6b,
        // GutscheinBefehlTest 13b); kommt er VORHER aus der Ablage, faengt ihn dieser
        // Zweig - sonst ginge er aus dem Befehl heraus, ohne Antwort an den Manager und
        // ohne die Zeile mit der Bestellung.
        String zweig = koerper(plugintext(),
                "private BundBefehle.Freischaltzweig freischaltzweig()");
        assertEquals(2, zweig.split("catch \\(RuntimeException \\| LinkageError stoerung\\)",
                        -1).length - 1,
                "gold und gutschein fangen um die Regel RuntimeException UND LinkageError");
        assertFalse(zweig.contains("catch (RuntimeException stoerung)"),
                "ein Fang nur fuer RuntimeException laesst den LinkageError heraus");
    }

    /** Der Koerper des Mitglieds, das mit {@code kopf} beginnt, bis zu seiner Klammer. */
    private static String koerper(String text, String kopf) {
        int anfang = text.indexOf(kopf);
        assertTrue(anfang >= 0, kopf + " fehlt in FreimarkenPlugin");
        int ende = text.indexOf("\n    }\n", anfang);
        assertTrue(ende >= 0, kopf + " hat keine schliessende Klammer");
        return text.substring(anfang, ende);
    }

    @Test
    @DisplayName("31ek - jeder Befehlsbaum wird angemeldet, und keiner umgeleitet")
    void jederBefehlsbaumWirdAngemeldet() {
        // KEINE UMLEITUNG, in keiner Quelle: Eine Umleitung ist ein zweiter Weg zu
        // einem Knoten, und Brigadier fragt dabei dessen requires nicht.
        var mitUmleitung = new TreeSet<String>();
        for (Path datei : Quellen.alle()) {
            String text = Quellen.text(datei);
            if (text.contains(".redirect(") || text.contains(".fork(")) {
                mitUmleitung.add(datei.getFileName().toString());
            }
        }
        assertEquals(Set.of(), mitUmleitung,
                "Diese Dateien leiten einen Befehlsknoten um. Brigadier prueft das"
                        + " requires des ZIELS nicht - eine Umleitung in einen"
                        + " geschuetzten Zweig oeffnet ihn fuer jeden, und 31eh"
                        + " bleibt dabei gruen: " + mitUmleitung);

        String plugin = plugintext();
        var gefunden = new ArrayList<String>();
        String marke = "verzeichnis.register(";
        int stelle = 0;
        while (true) {
            stelle = plugin.indexOf(marke, stelle);
            if (stelle < 0) {
                break;
            }
            String roh = argumenttext(plugin, stelle + marke.length(), true);
            // DER SCHWANZ des Ausdrucks: das zuletzt gerufene .name(). Der ganze
            // Ausdruck waere bei der Wolkeninsel ein halber Bildschirm voll
            // Konstruktorargumenten - und die gehoeren nicht in diese Tafel.
            String schwanz = roh;
            if (schwanz.endsWith(")")) {
                int tief = 0;
                int i = schwanz.length() - 1;
                while (i >= 0) {
                    if (schwanz.charAt(i) == ')') {
                        tief++;
                    } else if (schwanz.charAt(i) == '(') {
                        tief--;
                        if (tief == 0) {
                            break;
                        }
                    }
                    i--;
                }
                int punkt = schwanz.lastIndexOf('.', i);
                if (punkt >= 0) {
                    schwanz = schwanz.substring(punkt + 1);
                }
            }
            gefunden.add(schwanz);
            stelle += marke.length();
        }
        java.util.Collections.sort(gefunden);
        assertEquals(ANGEMELDETE_BAEUME.stream().sorted().toList(), gefunden,
                "Es wird ein anderer Satz Befehlsbaeume angemeldet als in dieser"
                        + " Tafel. Faellt eine Anmeldung weg, gibt es den Befehl"
                        + " nicht mehr - und auf der Konsole antwortet ein"
                        + " spielerpflichtiger Befehl wortgleich wie einer, den es"
                        + " nicht gibt. Kommt eine dazu, ist sie ein zweiter Weg zu"
                        + " einem Baum, den es schon gibt.");
    }

    @Test
    @DisplayName("31ep - die Kosmetikablage entsteht in BEIDEN Betriebsarten von richteAblageEin"
            + " und geht ins Freistadtbuch")
    void kosmetikablageInBeidenBetriebsarten() {
        // DIESELBE GESTALT WIE 31em, fuer die Kosmetik [Plan 15 Zeile 18a]. Alle drei
        // Verdrahtungen sind von aussen unsichtbar, wenn sie fehlen:
        //
        // 1. OHNE DIE ABLAGE IM FLUECHTIGEN ZWEIG ist kosmetikablage dort null - wer sie
        //    braucht, stuerzt erst beim ersten Kauf ab oder, als Pflichtparameter,
        //    schon beim Start.
        // 2. OHNE DIE MARIADB-FASSUNG laege gekaufte Kosmetik im Arbeitsspeicher. Die
        //    Goldmark dafuer ist in der Datenbank abgebucht, die Ware nach dem naechsten
        //    Neustart weg - und der Primaerschluessel, der den Doppelkauf zwischen zwei
        //    Servern abfaengt, waere keiner.
        //
        // Die Reihenfolge haelt, dass jede Zeile in IHREM Zweig steht: Der fluechtige
        // endet vor dem Verbinden, der mit Datenbank beginnt danach. Vertauscht liefe der
        // fluechtige Betrieb gegen eine Datenbank, die es nicht gibt.
        String ablage = koerper(plugintext(), "private boolean richteAblageEin(");
        int fluechtig = ablage.indexOf("kosmetikablage = new SpeicherKosmetik();");
        int verbunden = ablage.indexOf("datenbank.migriere();");
        int maria = ablage.indexOf("kosmetikablage = new MariaKosmetik(datenbank);");
        assertTrue(fluechtig >= 0, "ohne Datenbank gibt es keine Kosmetikablage");
        assertTrue(maria >= 0, "mit Datenbank liegt die Kosmetik nicht in MariaDB - sie"
                + " waere nach dem naechsten Neustart weg, die Goldmark dafuer nicht");
        assertTrue(verbunden >= 0, "richteAblageEin verbindet sich nicht mehr mit"
                + " datenbank.migriere() - dann prueft diese Tafel die Zweige nicht");
        assertTrue(fluechtig < verbunden && verbunden < maria,
                "die zwei Fassungen stehen im falschen Zweig von richteAblageEin");
        // GENAU ZWEI ZUWEISUNGEN im ganzen Plugin, und nicht nur die erste gefunden: Eine
        // zweite Gestalt hinter der Maria-Zeile - ein spaeterer Rueckfall auf den
        // Arbeitsspeicher, in welcher Schreibweise auch immer - legte die Kosmetik mit
        // Datenbank in den Speicher. Die Goldmark waere in MariaDB abgebucht und die Ware
        // nach dem Neustart weg; indexOf saehe nur die erste Zeile und bliebe gruen.
        var zuweisung = java.util.regex.Pattern.compile("\\bkosmetikablage\\s*=(?!=)")
                .matcher(plugintext());
        int zuweisungen = 0;
        while (zuweisung.find()) {
            zuweisungen++;
        }
        assertEquals(2, zuweisungen, "kosmetikablage wird " + zuweisungen + " mal"
                + " zugewiesen - erwartet sind genau die zwei Zeilen in richteAblageEin, eine"
                + " je Zweig");

        // 3. DAS FREISTADTBUCH BEKOMMT GENAU DIESE ABLAGE [K3]. Bekaeme es eine eigene -
        //    etwa eine frische Speicherfassung -, raeumte das Ende einer Stadt im
        //    Arbeitsspeicher, und Banner und Kartenfarbe blieben in MariaDB stehen. Jede
        //    Probe bliebe gruen: Beide Ablagen tun genau, was man ihnen sagt.
        var buchbau = java.util.regex.Pattern.compile("new Freistadtbuch\\(([^;]*)\\);")
                .matcher(plugintext());
        assertTrue(buchbau.find(), "das Plugin baut kein Freistadtbuch mehr - dann prueft"
                + " diese Tafel nichts");
        String argumente = buchbau.group(1).replaceAll("\\s+", " ").trim();
        assertTrue(argumente.endsWith(", kosmetikablage, zug"),
                "das Freistadtbuch bekommt nicht Kosmetikablage und Zug des Plugins: "
                        + argumente);
        assertFalse(buchbau.find(), "ein zweites Freistadtbuch im Plugin - welches"
                + " raeumt den Schmuck?");
    }

    @Test
    @DisplayName("31ex - der Zug leert nach einem Wurf GENAU die Zwischenspeicher, aus denen das Plugin liest")
    void zugLeertDieBenutztenZwischenspeicher() {
        // Bekaeme er zwei neue, leerte er die falschen: Die Datenbank naehme den Zug zurueck,
        // und der Bauschutz fragte weiter Zeilen, die es nie gab. Keine Probe saehe es - jede
        // baut ihren Zug selbst.
        String ablage = koerper(plugintext(), "private boolean richteAblageEin(")
                .replaceAll("\\s+", " ");
        int verbunden = ablage.indexOf("datenbank.migriere();");
        int fluechtig = ablage.indexOf("zug = new Speicherzug();");
        int maria = ablage.indexOf("zug = new Datenbankzug(datenbank, besitz,"
                + " grundstuecksablage);");
        assertTrue(0 <= fluechtig && fluechtig < verbunden && verbunden < maria,
                "jede Betriebsart braucht ihren Zug");
        assertTrue(ablage.contains("lager = besitz;"), "besitz ist nicht das Lager des Plugins");
        assertTrue(ablage.lastIndexOf(" grundstuecksablage = ") < maria,
                "der Zug bekaeme die Grundstuecke von vorher");
        for (String feld : List.of("lager", "grundstuecksablage", "zug")) {
            assertEquals(2, java.util.regex.Pattern.compile("\\b" + feld + "\\s*=(?!=)")
                    .matcher(plugintext()).results().count(), feld + ": eine Zuweisung je"
                    + " Betriebsart - eine dritte liefe am Zug vorbei");
        }
    }

    @Test
    @DisplayName("31eq - die Pruefung der Postennamen nennt auch die Kosmetik - beim Start UND nach jedem Neuladen")
    void postennamenAuchFuerDieKosmetik() {
        // WAS genannt wird, rechnet Muenzname.ohneWort, und MuenznameTest haelt, dass
        // dort die Kosmetik mitlaeuft. Dass die Pruefung GERUFEN wird, haelt 31ab. Diese
        // Tafel haelt das Stueck dazwischen: dass die Startpruefung des Plugins genau diese
        // Rechnung benutzt - mit dem Muenzhaus, das GILT, und dem Buch der Sprache. Eine
        // eigene Schleife nur ueber den Katalog bliebe neben gruenen Proben unsichtbar, und
        // am Namen eines Spielers stuende ein Pfad.
        String plugin = plugintext();
        String pruefung = koerper(plugin, "private void nennePostenOhneWort(");
        assertTrue(pruefung.contains("Muenzname.ohneWort(wirtschaft.werte().muenzhaus(),"),
                "nennePostenOhneWort rechnet nicht mehr ueber Muenzname.ohneWort");
        assertTrue(pruefung.contains("sprachstand.buch().saetze().containsKey(pfad)"),
                "nennePostenOhneWort fragt nicht mehr das Buch der Sprache");
        // [R2, R1-G4] UND DIE ZEILE GEHT AN DEN EMPFAENGER - wer neu laedt, liest sie dort.
        // Bis R2 hielt das allein die Zahl der Sendestellen in 31c: Ein Sendeaufruf, der
        // anderswo dazukommt, haette einen weggefallenen hier verdeckt.
        assertTrue(pruefung.contains("empfaenger.sendMessage(Component.text(zeile,"),
                "nennePostenOhneWort schickt die Zeile nicht mehr an den Empfaenger - wer"
                        + " neu laedt, liest das fehlende Wort nie");

        // BEIDE WEGE ZUM SELBEN STAND [K2-F2]: Ein Posten gilt nach /freimarken neuladen
        // sofort. Die Pruefung laeuft darum beim Start UND am Ende des Neuladens - dort
        // NACH Wirtschaft und Sprache, denn erst dann passen Posten und Zeile zusammen,
        // und mit dem Empfaenger, damit der Betreiber es dort liest, wo er geladen hat.
        // 31ab sieht das nicht: Mit zwei Aufrufen bliebe sie gruen, wenn einer fehlt.
        String start = koerper(plugin, "public void onEnable(");
        assertTrue(start.contains("nennePostenOhneWort("),
                "onEnable prueft die Postennamen nicht mehr - ein fehlendes Wort faellt"
                        + " beim Start niemandem auf");
        String neuladen = koerper(plugin, "private void neulade(");
        int wirtschaftTeil = neuladen.indexOf("wirtschaftAntwort(empfaenger, wer);");
        int sprachTeil = neuladen.indexOf("sprachAntwort(empfaenger, wer);");
        int nennung = neuladen.indexOf("nennePostenOhneWort(empfaenger);");
        assertTrue(wirtschaftTeil >= 0 && sprachTeil >= 0,
                "neulade hat seine zwei Antworten nicht mehr - dann prueft diese Tafel"
                        + " die Folge nicht");
        assertTrue(nennung >= 0, "neulade prueft die Postennamen nicht - ein Posten ohne"
                + " Wort gilt sofort, und erst der naechste Neustart sagte es");
        assertTrue(nennung > wirtschaftTeil && nennung > sprachTeil,
                "neulade prueft die Postennamen VOR Wirtschaft oder Sprache - dann prueft"
                        + " es den alten Stand");
    }

    @Test
    @DisplayName("31er - jeder Aufruf des Kosmetikhauses bekommt den STANDORT, keiner ein leeres Optional")
    void kosmetikhausBekommtDenStandort() {
        // REGEL OHNE ANSCHLUSS [Plan 15 Zeile 18a, K4]: Das Kosmetikhaus entscheidet am
        // Standort, wem Stadtschmuck gehoert und ob er gekauft werden darf. Reicht ein
        // Zweig statt des Standorts ein leeres Optional herein, ist Stadtschmuck dort still
        // unkaufbar (KEINE_STADT) oder die Tafel zeigt ihn nie als gekauft - und jede Probe
        // des Kerns bleibt gruen, denn sie gibt den Standort selbst herein.
        //
        // Gehalten wird: Jeder Aufruf von pruefe, kaufe, trage, lege und tafel endet auf
        // "hier", jedes "hier" vom Typ Optional<Parzelle> kommt aus stadtHier.apply, und
        // keines wird danach neu belegt. Die ZAHL je Methode haelt, dass das Muster keinen
        // Aufruf uebersieht (Notiz waechter-sieht-nur-einen-teil).
        String befehle = Quellen.text(datei("ParzellenBefehle.java"));
        var aufruf = Pattern.compile("kosmetikhaus\\.(pruefe|kaufe|trage|lege|tafel)\\(")
                .matcher(befehle);
        Map<String, Integer> je = new TreeMap<>();
        List<String> ohneStandort = new ArrayList<>();
        while (aufruf.find()) {
            je.merge(aufruf.group(1), 1, Integer::sum);
            String argumente = argumenttext(befehle, aufruf.end(), false);
            String letztes = argumente.substring(argumente.lastIndexOf(',') + 1).trim();
            if (!letztes.equals("hier")) {
                ohneStandort.add(aufruf.group(1) + "(" + argumente + ")");
            }
        }
        assertEquals(Map.of("kaufe", 1, "lege", 1, "pruefe", 1, "tafel", 1, "trage", 1),
                je, "die Aufrufe des Kosmetikhauses in ParzellenBefehle - kommt einer dazu,"
                        + " gehoert er hier eingetragen und muss den Standort bekommen");
        assertEquals(List.of(), ohneStandort,
                "diese Aufrufe bekommen nicht den Standort: " + ohneStandort);
        var standort = Pattern.compile("Optional<Parzelle>\\s+hier\\s*=\\s*([^;]*);")
                .matcher(befehle);
        int standorte = 0;
        while (standort.find()) {
            standorte++;
            assertEquals("stadtHier.apply(spieler)", standort.group(1).trim(),
                    "ein Standort kommt nicht aus der Naht: " + standort.group());
        }
        assertEquals(4, standorte, "kaufZeilen, zeigeKosmetik, trage und lege holen je"
                + " einmal den Standort");
        int belegt = treffer(Pattern.compile("\\bhier\\s*=(?!=)"), befehle);
        int erklaert = treffer(Pattern.compile("Optional<\\w+>\\s+hier\\s*=(?!=)"), befehle);
        assertEquals(erklaert, belegt, "ein \"hier\" wird nach seiner Erklaerung neu belegt"
                + " - etwa mit Optional.empty()");

        // UND DIE NAHT SELBST: Was das Plugin als Standort hereingibt, ist ohne Server
        // nicht zu betreten. Gibt es dort immer "keine Stadt" zurueck, bleibt jede Probe
        // gruen - sie setzt den Standort selbst. Gefragt wird das Freistadtbuch am
        // SCHLUESSEL der Welt, auf der der Spieler steht, an seinen Blockkoordinaten.
        String plugin = plugintext();
        int bau = plugin.indexOf("new ParzellenBefehle(");
        assertTrue(bau >= 0, "das Plugin baut die Befehle nicht mehr - dann prueft dies"
                + " nichts");
        String argumente = argumenttext(plugin, bau + "new ParzellenBefehle(".length(),
                false);
        // K48: Die Frage steht in EINER Methode (stadtAn), die auch das Menue "Meine
        // Kosmetik" nutzt - die Befehle bekommen sie als this::stadtAn.
        assertTrue(argumente.endsWith("kosmetikhaus, this::stadtAn"),
                "der Standort im Plugin kommt nicht aus stadtAn: "
                        + argumente.substring(Math.max(0, argumente.length() - 300)));
        int stelle = plugin.indexOf("stadtAn(\n            org.bukkit.entity.Player spieler) {");
        assertTrue(stelle >= 0, "die Methode stadtAn fehlt");
        String koerper = plugin.substring(stelle, plugin.indexOf("\n    }\n", stelle))
                .replaceAll("\\s+", " ");
        assertTrue(koerper.contains("return freistadtbuch == null ? java.util.Optional.empty()"
                        + " : freistadtbuch.stadtAn(spieler.getWorld().key().asString(),"
                        + " spieler.getLocation().getBlockX(),"
                        + " spieler.getLocation().getBlockZ());"),
                "der Standort im Plugin fragt nicht das Freistadtbuch am Ort des Spielers: "
                        + koerper);
    }

    @Test
    @DisplayName("31es - um jeden Aufruf des Kosmetikhauses faengt der Befehl auch LinkageError, und im Versuch steht nur der Aufruf")
    void kosmetikhausAufrufeFangenLinkageError() {
        // [K3-Fangregel] DIESELBE GESTALT WIE 31eo: Das Kosmetikhaus faengt vor dem Griff
        // nur RuntimeException, wie das Muenzhaus. Ein LinkageError aus dem Griff
        // verliesse es - ohne Fang im Befehl ginge er hinaus, ohne Antwort an den Spieler
        // und ohne die Zeile mit Posten und Fehlertyp, obwohl der Posten womoeglich schon
        // angelegt ist. MarkBefehlTest 39aa haelt den Kauf; diese Tafel haelt JEDEN Weg.
        //
        // [R2, K4-G1] UND IM VERSUCH STEHT NUR DER AUFRUF (samt Standort): kein Protokoll,
        // kein Satzbau, kein Senden. Stuenden sie darin und wuerfen nach einem gelungenen
        // Kauf, laese der Spieler "abgebucht ist nichts", waehrend abgebucht ist - und die
        // Zeile im Protokoll sagte dasselbe.
        String befehle = Quellen.text(datei("ParzellenBefehle.java"));
        var aufruf = Pattern.compile("kosmetikhaus\\.(\\w+)\\(").matcher(befehle);
        int gesehen = 0;
        List<String> ungefangen = new ArrayList<>();
        List<String> zuWeit = new ArrayList<>();
        while (aufruf.find()) {
            gesehen++;
            int versuch = befehle.lastIndexOf("try {", aufruf.start());
            int fangDavor = befehle.lastIndexOf("} catch (", aufruf.start());
            int fang = befehle.indexOf("} catch (", aufruf.start());
            boolean imVersuch = versuch >= 0 && versuch > fangDavor;
            boolean beides = fang >= 0 && befehle.startsWith(
                    "} catch (RuntimeException | LinkageError ", fang);
            if (!imVersuch || !beides) {
                ungefangen.add(aufruf.group(1));
                continue;
            }
            String imFang = befehle.substring(versuch, fang);
            for (String verboten : List.of("protokolliere(", "Kosmetiktext.",
                    "kosmetiktafelZeilen(", "sendMessage", "antwort(")) {
                if (imFang.contains(verboten)) {
                    zuWeit.add(aufruf.group(1) + " mit " + verboten);
                }
            }
        }
        assertEquals(6, gesehen, "kennt, pruefe, kaufe, tafel, trage und lege - findet das"
                + " Muster weniger, ist es nachzuziehen, nicht die Zahl");
        assertEquals(List.of(), ungefangen, "diese Aufrufe stehen nicht in einem Versuch,"
                + " der RuntimeException UND LinkageError faengt: " + ungefangen);
        assertEquals(List.of(), zuWeit, "im Versuch um das Kosmetikhaus steht mehr als der"
                + " Aufruf - ein Wurf aus Protokoll oder Satzbau saehe dann aus wie einer aus"
                + " dem Haus: " + zuWeit);
    }

    @Test
    @DisplayName("31et - die Anzeige am Namen ist verdrahtet: Chat, Meldung, Neuladen, Abschalten")
    void anzeigeAmNamenIstVerdrahtet() {
        // [Plan 15 Zeile 18a, K5] DIESELBE GESTALT WIE 31eb: Der Kosmetikstand, das
        // Namensschild und die Chatzeile haben ihre Proben - und genau darum koennen die
        // Anschluesse stumm leer werden. Ein Kauf ohne Meldung zeigte den Titel erst beim
        // naechsten Beitritt, ein Neuladen ohne Erneuern liesse einen abgeschalteten Ort
        // stehen, ein Abschalten ohne Aufraeumen liesse unsere Teams fuer immer in der
        // scoreboard.dat. Keine Probe betritt onEnable, neulade oder onDisable.
        String wache = Quellen.text(datei("Chatwache.java"));

        // 1. DER CHATZWEIG: auf HIGH und nur fuer Zeilen, die keiner abgesagt hat - also
        // NACH Straf- und Gutscheinwache. Er setzt den Renderer und sonst nichts: kein
        // Abbruch, keine geaenderte Nachricht, kein Blick in die Ablage (der Chatfaden
        // hat keine Datenbankverbindung).
        int zweig = wache.indexOf("public void beimChat(AsyncChatEvent ereignis)");
        assertTrue(zweig >= 0, "der Zuhoerer fuer AsyncChatEvent fehlt");
        int anmerkung = wache.lastIndexOf("@EventHandler", zweig);
        assertTrue(anmerkung >= 0, "der Chatzweig traegt kein @EventHandler");
        assertEquals("@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)",
                wache.substring(anmerkung, zweig).strip(),
                "die Chatwache hoert nicht auf HIGH mit ignoreCancelled - dann rendert sie"
                        + " auch abgesagte Zeilen oder vor den Wachen, die absagen");
        assertEquals(1, Quellen.zaehle(wache, "@EventHandler"), "genau ein Zuhoerer");
        assertTrue(wache.contains("ereignis.renderer(ChatRenderer.viewerUnaware("),
                "der Zweig setzt keinen Renderer - dann sieht niemand Titel oder Farben");
        for (String verboten : List.of("setCancelled", ".message(", "ablage")) {
            assertFalse(wache.contains(verboten), "die Chatwache enthaelt \"" + verboten
                    + "\" - sie setzt NUR den Renderer");
        }

        // 2. DIE MELDUNG nach Kauf, Anlegen und Ablegen erreicht den Kosmetikstand.
        String plugin = plugintext();
        int haus = plugin.indexOf("new Kosmetikhaus(");
        assertTrue(haus >= 0, "das Plugin baut kein Kosmetikhaus");
        String meldung = argumenttext(plugin, haus + "new Kosmetikhaus(".length(), false);
        assertTrue(meldung.contains("art.traeger() == Kosmetikart.Traeger.SPIELER"
                        + " && kosmetikstand != null) { kosmetikstand.erneuere(traeger);"),
                "der Kosmetikwandel ruft nicht kosmetikstand.erneuere fuer Spielerschmuck:"
                        + " " + meldung);

        // 3. NEULADEN: erst Wirtschaft und Sprache, dann der Bericht ueber verwaiste
        // Auswahlen und das Erneuern aller Anwesenden.
        String neuladen = koerper(plugin, "private void neulade(");
        int sprachTeil = neuladen.indexOf("sprachAntwort(empfaenger, wer);");
        int wirtschaftTeil = neuladen.indexOf("wirtschaftAntwort(empfaenger, wer);");
        int bericht = neuladen.indexOf("nenneVerwaisteKosmetik(empfaenger);");
        int erneuern = neuladen.indexOf("zeigeKosmetikAllen();");
        assertTrue(sprachTeil >= 0 && wirtschaftTeil >= 0, "neulade hat seine zwei"
                + " Antworten nicht mehr - dann prueft diese Tafel die Folge nicht");
        assertTrue(bericht > sprachTeil && bericht > wirtschaftTeil,
                "neulade nennt verwaiste Kosmetik nicht NACH Wirtschaft und Sprache");
        assertTrue(erneuern > sprachTeil && erneuern > wirtschaftTeil,
                "neulade erneuert die Anzeige am Namen nicht NACH Wirtschaft und Sprache"
                        + " - ein abgeschalteter Ort bliebe bis zum Beitritt stehen");
        assertTrue(koerper(plugin, "private void zeigeKosmetikAllen(")
                        .contains("kosmetikstand.alleErneuern()"),
                "zeigeKosmetikAllen erneuert nichts");
        String verwaist = String.join(" ",
                koerper(plugin, "private void nenneVerwaisteKosmetik(").split("\\s+"));
        assertTrue(verwaist.contains("Kosmetikstand.verwaisteZeilen(kosmetikablage"
                        + ".angelegtJePosten(), wirtschaft.werte().muenzhaus().kosmetik())"),
                "der Bericht rechnet nicht ueber Kosmetikstand.verwaisteZeilen mit der"
                        + " Zaehlung der Ablage und der geltenden Kosmetik");

        // 4. DER START: der Bericht und, als LETZTES, das Erneuern aller Anwesenden.
        String start = koerper(plugin, "public void onEnable(");
        assertTrue(start.contains("nenneVerwaisteKosmetik(Audience.empty());"),
                "onEnable nennt verwaiste Kosmetik nicht");
        assertTrue(start.strip().endsWith("zeigeKosmetikAllen();"),
                "onEnable erneuert die Anzeige am Namen nicht als Letztes");

        // 5. DAS ABSCHALTEN raeumt auf, und zwar VOR dem Schliessen der Datenbank - und IM
        // FANG [R2, K5-G4]: Wirft das Aufraeumen (auch ein LinkageError), muessen
        // datenbank.close() und das Abnehmen des Befehlsfilters trotzdem laufen, und die
        // SEVERE-Zeile sagt mit dem Typ, was liegen blieb.
        String ende = koerper(plugin, "public void onDisable(");
        int beendet = ende.indexOf("kosmetikstand.beende()");
        int geschlossen = ende.indexOf("datenbank.close()");
        assertTrue(beendet >= 0, "onDisable raeumt die Anzeige am Namen nicht auf - unsere"
                + " Teams blieben in der scoreboard.dat");
        assertTrue(geschlossen > beendet, "onDisable raeumt erst NACH datenbank.close() auf");
        int versuch = ende.lastIndexOf("try {", beendet);
        int fangDavor = ende.lastIndexOf("} catch (", beendet);
        int fang = ende.indexOf("} catch (", beendet);
        assertTrue(versuch >= 0 && versuch > fangDavor && fang > beendet
                        && ende.startsWith("} catch (RuntimeException | LinkageError ", fang),
                "kosmetikstand.beende() steht nicht in einem Versuch, der RuntimeException"
                        + " UND LinkageError faengt - ein Wurf liesse datenbank.close() und"
                        + " den Befehlsfilter liegen");
        int fangEnde = ende.indexOf("}", ende.indexOf("{", fang));
        String fangKoerper = ende.substring(fang, fangEnde);
        assertTrue(fangKoerper.contains("getLogger().severe(")
                        && fangKoerper.contains("getSimpleName()"),
                "der Fang um das Aufraeumen schreibt keine SEVERE-Zeile mit dem Typ: "
                        + fangKoerper);
        assertTrue(geschlossen > fang, "datenbank.close() steht nicht HINTER dem Fang");
        assertTrue(ende.indexOf("befehlsfilter.nimmAb()") > geschlossen,
                "der Befehlsfilter geht nicht als Letztes ab");

        // 6. DAS HOLEN: Das Team steht auf dem HAUPT-Scoreboard, und die Reste eines
        // Absturzes werden gefegt, BEVOR irgendein Teil des Starts abbrechen kann
        // [R2, K5-G4] - also vor dem ersten disablePlugin in onEnable. Bis R2 fegte erst
        // richteSpielzeitEin, und ein Start, der an der Datenbank scheiterte, liess die
        // Teams stehen. Und es ist DASSELBE Namensschild, das der Kosmetikstand bekommt.
        String gesamt = String.join(" ", start.split("\\s+"));
        assertTrue(gesamt.contains("namensschild = new Namensschild( () -> getServer()"
                        + ".getScoreboardManager().getMainScoreboard(), getLogger());"),
                "das Namensschild bekommt nicht das Haupt-Scoreboard - oder entsteht nicht"
                        + " in onEnable");
        int gefegt = gesamt.indexOf("namensschild.fegeReste()");
        int ersterAbbruch = gesamt.indexOf("disablePlugin(this)");
        assertTrue(gefegt >= 0 && ersterAbbruch > gefegt,
                "die Reste eines Absturzes werden nicht VOR dem ersten Abbruch des Starts"
                        + " gefegt");
        // [R3, R2-Fund 3] UND IM FANG, wie das Aufraeumen in Punkt 5: Wirft das fruehe
        // Fegen (Team.unregister, ein fehlender ScoreboardManager), bricht sonst onEnable
        // ab, und Bukkit schaltet das ganze Freimarken ab - die Wirtschaft liegt still
        // wegen einer Kosmetik-Aufraeumzeile.
        assertEquals(1, Quellen.zaehle(gesamt, "namensschild.fegeReste()"),
                "genau ein fruehes Fegen in onEnable");
        int fegVersuch = gesamt.lastIndexOf("try {", gefegt);
        int fangDavorFegen = gesamt.lastIndexOf("} catch (", gefegt);
        int fegFang = gesamt.indexOf("} catch (", gefegt);
        assertTrue(fegVersuch >= 0 && fegVersuch > fangDavorFegen && fegFang > gefegt
                        && gesamt.startsWith("} catch (RuntimeException | LinkageError ",
                                fegFang),
                "namensschild.fegeReste() steht nicht in einem Versuch, der RuntimeException"
                        + " UND LinkageError faengt - ein Wurf schaltete das ganze Plugin ab");
        String fegFangKoerper = gesamt.substring(fegFang,
                gesamt.indexOf("}", gesamt.indexOf("{", fegFang + 1)));
        assertTrue(fegFangKoerper.contains("getLogger().severe(")
                        && fegFangKoerper.contains("getSimpleName()"),
                "der Fang um das fruehe Fegen schreibt keine SEVERE-Zeile mit dem Typ: "
                        + fegFangKoerper);
        assertEquals(1, Quellen.zaehle(plugin, "new Namensschild("),
                "ein zweites Namensschild - welches merkt sich, was wir gesetzt haben?");
        String spielzeit = String.join(" ",
                koerper(plugin, "private void richteSpielzeitEin(").split("\\s+"));
        assertTrue(spielzeit.contains("new Kosmetikstand(kosmetikablage, () ->"
                        + " wirtschaft.werte().muenzhaus().kosmetik(), sprache,"
                        + " namensschild,"),
                "der Kosmetikstand bekommt nicht das Namensschild aus onEnable");
    }

    /** Die Anmerkung vor einem Zuhoerer, ohne Leerraum am Rand - oder {@code null}. */
    private static String anmerkungVor(String text, String kopf) {
        int zweig = text.indexOf(kopf);
        assertTrue(zweig >= 0, kopf + " fehlt - dann prueft diese Tafel nichts");
        int anmerkung = text.lastIndexOf("@EventHandler", zweig);
        if (anmerkung < 0 || text.lastIndexOf('}', zweig) > anmerkung) {
            return null;
        }
        return text.substring(anmerkung, zweig).strip();
    }

    @Test
    @DisplayName("31eu - der Schaden des Kosmetikfeuerwerks endet auf LOWEST, bevor Countdown und Ruestungsschutz ihn sehen")
    void feuerwerksschadenIstGepaart() {
        // [Plan 15 Zeile 18a, K6] EINE PAARUNG UEBER DREI DATEIEN, und keine Probe kann sie
        // durchlaufen: Das Schadensereignis ist ohne Server nicht zu bauen. Eine Rakete, die
        // zuendet, trifft jedes Wesen in der Naehe. Die Feuerwerkswache bricht diesen
        // Schaden ab - auf LOWEST und OHNE ignoreCancelled, damit sie zuerst kommt und auch
        // dann, wenn schon jemand abgesagt hat. Die zwei Wachen, die sonst darauf
        // reagierten, hoeren nur auf Ungesagtes: der Countdown von /warp (bricht beim
        // Schaden ab) und der Schutz der Ruestungsstaender. Steht eine der drei Anmerkungen
        // anders, bricht ein Beitrittsfeuerwerk am Spawn fremde Countdowns ab, oder der
        // Abbruch kommt zu spaet.
        String feuerwerk = Quellen.text(datei("Feuerwerkwache.java"));
        String kopf = "public void beimSchaden(EntityDamageByEntityEvent ereignis)";
        assertEquals("@EventHandler(priority = EventPriority.LOWEST)",
                anmerkungVor(feuerwerk, kopf),
                "die Feuerwerkswache bricht den Schaden nicht auf LOWEST ohne ignoreCancelled"
                        + " ab");
        String zweig = feuerwerk.substring(feuerwerk.indexOf(kopf),
                feuerwerk.indexOf("\n    }\n", feuerwerk.indexOf(kopf)));
        assertTrue(zweig.contains("if (istKosmetikfeuerwerk(ereignis.getDamager(), marke)) {"
                        + "\n            ereignis.setCancelled(true);"),
                "der Zweig fragt nicht istKosmetikfeuerwerk mit dem Angreifer und der Marke,"
                        + " oder bricht nicht ab: " + zweig);
        assertEquals(1, Quellen.zaehle(feuerwerk, "EntityDamageByEntityEvent ereignis"),
                "genau ein Schadenszweig in der Feuerwerkswache");

        // [R3, K6-Fund 3] JEDER ZUHOERER auf EntityDamageEvent und seine Unterklassen,
        // geerntet und nicht von Hand genannt: Ein kuenftiger Kampf- oder Trefferzaehler
        // ohne ignoreCancelled saehe den abgebrochenen Schaden des Feuerwerks. Bis R3
        // nannte die Tafel nur zwei Gegenueber mit Namen.
        //
        // [R4, Gutachten R3 Fund 4] PER REFLEXION GEERNTET und nicht mehr per Muster ueber
        // den Quelltext: Das Muster traf nur die Gestalten, die sein Autor im Kopf hatte -
        // eine Annotation am Parameter oder ein anderer Modifikator, und der Zuhoerer kam
        // gar nicht erst in die Liste, die die Anzahl haelt (Notiz
        // waechter-sieht-nur-einen-teil). Jetzt zaehlt jede Methode mit @EventHandler,
        // deren einziger Parametertyp EntityDamageEvent ist oder erbt - wie Bukkit sie
        // anmeldet, gleich wie sie geschrieben ist.
        //
        // Ausgenommen ist nur, was hier MIT GRUND steht.
        Map<String, String> ausnahmen = Map.of(
                "Feuerwerkwache.beimSchaden", "bricht den Schaden selbst ab - LOWEST und auch"
                        + " Abgesagtes (siehe oben)",
                "Messwache.beimSchlagen", "zaehlt einen abgewehrten Schlag trotzdem als"
                        + " Schlag; der Angreifer der Rakete ist kein Spieler");
        List<String> gefunden = new ArrayList<>();
        for (Class<?> klasse : pluginklassen()) {
            for (java.lang.reflect.Method methode : klasse.getDeclaredMethods()) {
                org.bukkit.event.EventHandler anmerkung =
                        methode.getAnnotation(org.bukkit.event.EventHandler.class);
                if (anmerkung == null || methode.getParameterCount() != 1
                        || !org.bukkit.event.entity.EntityDamageEvent.class.isAssignableFrom(
                                methode.getParameterTypes()[0])) {
                    continue;
                }
                String name = klasse.getName().substring(klasse.getPackageName().length() + 1)
                        + "." + methode.getName();
                gefunden.add(name);
                if (ausnahmen.containsKey(name)) {
                    continue;
                }
                assertTrue(anmerkung.ignoreCancelled()
                                && anmerkung.priority() != org.bukkit.event.EventPriority.LOWEST,
                        name + " hoert auf " + methode.getParameterTypes()[0].getSimpleName()
                                + " ohne ignoreCancelled (oder auf LOWEST) - dann sieht er den"
                                + " abgebrochenen Schaden des Feuerwerks doch: " + anmerkung);
            }
        }
        assertTrue(gefunden.containsAll(ausnahmen.keySet()), "eine Ausnahme ohne Zuhoerer"
                + " - die Liste ist veraltet: " + gefunden);
        // DIE ANZAHL UND DIE NAMEN: Ein neuer Zuhoerer macht diese Zeile rot - pruef ihn
        // oben, dann nimm ihn hier dazu.
        // [R61a] Ankunftsschutz.beimSchaden: LOW, ignoreCancelled - bricht nur ab.
        assertEquals(List.of("Ankunftsschutz.beimSchaden",
                        "Aufwaermzeit.beiSchaden", "Ausbauwache.wegWesenSchaden",
                        "Begleiterwache.beimSchaden", "Behaelterwache.beimRahmenschlag",
                        "Drachenflug.beimAngriff", "Drachenflug.beimSchaden",
                        // [R49b F49b] Sperre der Bett-/Anker-/Kristallexplosion am Drachen
                        // (HIGH, ignoreCancelled) und Heilkristall-Beitrag (MONITOR).
                        "Drachenwache.beimExplosionAmDrachen",
                        "Drachenwache.beimKristallschaden",
                        "Farmschutz.nachSchaden",
                        "Feuerwerkwache.beimSchaden",
                        "Gegnerwache.beimSchaden", "Gegnerwache.nachSchaden",
                        "Kampfmerker.beimSchaden",
                        "Leihgaben.beimPferdeschaden",
                        "Messwache.beimSchlagen", "Ortsfiguren.beimSchaden", "Rennleitung.beimSchaden",
                        "Schutzwache.beimWesenSchaden", "Stadtfrieden.beimSchaden",
                        "Stadtfrieden.beimWesenSchaden",
                        // [R49 G] zaehlt nur (MONITOR, ignoreCancelled).
                        "Ueberfallwache.nachSchaden"),
                gefunden.stream().sorted().toList(),
                "die Zuhoerer auf EntityDamageEvent und seine Unterklassen");
    }

    /**
     * Die uebersetzten Klassen des Plugins - DIESELBE Menge wie {@link Quellen#alle()},
     * samt ihrer inneren und namenlosen Klassen, geladen ueber den Klassenpfad dieser
     * Probe, ohne sie zu initialisieren [R4, Gutachten R3 Fund 4].
     *
     * <p>Gelesen wird der Ordner der uebersetzten Klassen, nicht {@code getDeclaredClasses}:
     * Jenes kennt keine namenlose Klasse, und ein {@code new Listener() { ... }} waere
     * unsichtbar. Dass die obersten Klassen genau die Quelldateien sind, wird geprueft -
     * sonst laese die Ernte einen veralteten Stand.
     */
    private static List<Class<?>> pluginklassen() {
        Path wurzel;
        try {
            wurzel = Path.of(Feuerwerkwache.class.getProtectionDomain().getCodeSource()
                    .getLocation().toURI()).resolve("de").resolve("freimarken")
                    .resolve("paper");
        } catch (java.net.URISyntaxException fehler) {
            throw new IllegalStateException(fehler);
        }
        List<String> dateien;
        try (java.util.stream.Stream<Path> lauf = java.nio.file.Files.list(wurzel)) {
            dateien = lauf.map(pfad -> pfad.getFileName().toString())
                    .filter(name -> name.endsWith(".class"))
                    .map(name -> name.substring(0, name.length() - ".class".length()))
                    .sorted().toList();
        } catch (java.io.IOException fehler) {
            throw new java.io.UncheckedIOException(fehler);
        }
        List<String> quellen = Quellen.alle().stream()
                .map(pfad -> pfad.getFileName().toString().replace(".java", ""))
                .sorted().toList();
        assertEquals(quellen, dateien.stream().filter(name -> !name.contains("$")).toList(),
                "die obersten uebersetzten Klassen in " + wurzel + " sind nicht die"
                        + " Quelldateien - lief die Uebersetzung nicht?");
        List<Class<?>> klassen = new ArrayList<>();
        ClassLoader lader = Feuerwerkwache.class.getClassLoader();
        for (String name : dateien) {
            try {
                klassen.add(Class.forName("de.freimarken.paper." + name, false, lader));
            } catch (ClassNotFoundException fehler) {
                throw new IllegalStateException(name + " liegt im Ordner, aber nicht im"
                        + " Klassenpfad", fehler);
            }
        }
        return List.copyOf(klassen);
    }

    @Test
    @DisplayName("31ev - Laufspur und Feuerwerk sind verdrahtet: Schritt, Weltschluessel, Marke, Abschalten")
    void spurUndFeuerwerkSindVerdrahtet() {
        // [Plan 15 Zeile 18a, K6] DIESELBE GESTALT WIE 31et: Die Wachen und die Hand haben
        // ihre Proben - und genau darum koennen die Anschluesse stumm leer werden. Keine
        // Probe betritt richteSpielzeitEin oder onDisable.
        //
        // 1. DIE SPUR auf MONITOR und nur fuer Schritte, die keiner abgesagt hat; das
        // Feuerwerk plant auf MONITOR, nach jedem, der den Beitritt noch entscheidet.
        assertEquals("@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)",
                anmerkungVor(Quellen.text(datei("Spurwache.java")),
                        "public void beimSchritt(PlayerMoveEvent ereignis)"),
                "die Spurwache hoert nicht auf MONITOR mit ignoreCancelled - dann zeichnet"
                        + " sie Schritte, die abgesagt wurden, oder vor denen, die absagen");
        assertEquals("@EventHandler(priority = EventPriority.MONITOR)",
                anmerkungVor(Quellen.text(datei("Feuerwerkwache.java")),
                        "public void beimBeitritt(PlayerJoinEvent ereignis)"),
                "die Feuerwerkswache plant nicht auf MONITOR");

        // 2. DER BAU: derselbe Kosmetikstand, die GELTENDEN Werte, weltschluessel als
        // Umrechnung, die stetige Uhr fuer die Spur und der Zeitplaner fuer das Feuerwerk.
        String plugin = plugintext();
        String spielzeit = String.join(" ",
                koerper(plugin, "private void richteSpielzeitEin(").split("\\s+"));
        assertTrue(spielzeit.contains("new Spurwache(kosmetikstand, () ->"
                        + " wirtschaft.werte().muenzhaus().kosmetik().spur(), effekthand,"
                        + " this::weltschluessel, () -> System.nanoTime() / 1_000_000L,"),
                "die Spurwache bekommt nicht Stand, geltende Werte, Hand, weltschluessel und"
                        + " die stetige Uhr");
        assertTrue(spielzeit.contains("feuerwerkwache = new Feuerwerkwache(kosmetikstand,"
                        + " () -> wirtschaft.werte().muenzhaus().kosmetik().feuerwerk(),"
                        + " effekthand, this::weltschluessel, (ticks, was) ->"
                        + " getServer().getScheduler().runTaskLater(this, was, ticks)::cancel,"
                        + " uhr::instant, getServer()::getPlayer, feuerwerksmarke,"),
                "die Feuerwerkswache bekommt nicht Stand, geltende Werte, Hand,"
                        + " weltschluessel, den Zeitplaner, die Uhr und DIESELBE Marke");

        // 3. EINE MARKE fuer Hand und Wache - erkennt die Wache eine andere als die, die
        // die Hand schreibt, bricht sie keinen Schaden ab.
        assertTrue(spielzeit.contains("NamespacedKey feuerwerksmarke = new"
                        + " NamespacedKey(this, Feuerwerkwache.MARKE); Effekthand effekthand ="
                        + " Effekthand.ueberBukkit(feuerwerksmarke);"),
                "die Hand bekommt nicht die Marke, die die Wache bekommt");
        assertEquals(1, Quellen.zaehle(plugin, "Effekthand.ueberBukkit("), "eine Hand");
        assertEquals(1, Quellen.zaehle(plugin, "new Feuerwerkwache("), "eine Wache, deren"
                + " geplante Zuendungen onDisable abbricht");

        // 4. DAS ABSCHALTEN bricht die geplanten Zuendungen ab - im Fang, vor dem
        // Kosmetikstand und vor dem Schliessen der Datenbank.
        String ende = koerper(plugin, "public void onDisable(");
        int abgebrochen = ende.indexOf("feuerwerkwache.beende()");
        assertTrue(abgebrochen >= 0, "onDisable bricht die geplanten Feuerwerke nicht ab");
        assertTrue(ende.indexOf("kosmetikstand.beende()") > abgebrochen,
                "die Feuerwerke werden erst NACH dem Kosmetikstand abgebrochen");
        int versuch = ende.lastIndexOf("try {", abgebrochen);
        int fang = ende.indexOf("} catch (", abgebrochen);
        assertTrue(versuch >= 0 && ende.lastIndexOf("} catch (", abgebrochen) < versuch
                        && ende.startsWith("} catch (RuntimeException | LinkageError ", fang),
                "feuerwerkwache.beende() steht nicht in einem Versuch, der RuntimeException"
                        + " UND LinkageError faengt");
    }

    @Test
    @DisplayName("31ew - die Karte der Freistaedte ist verdrahtet: keine Quelle kennt BlueMap [H42], Datei-Karte, Kauf, Neuladen, Abschalten")
    void karteIstVerdrahtet() {
        // [H42, Nutzerentscheid 12.12.] KEINE Abhaengigkeit zu BlueMap: keine Quelle
        // greift in dessen Pakete, und die plugin.yml nennt es nicht. Die Karte geht als
        // Datei hinaus; der Manager traegt sie ein.
        List<String> mitBlueMap = new ArrayList<>();
        String paket = "de." + "bluecolored";
        for (Path quelle : Quellen.alle()) {
            if (Quellen.text(quelle).contains(paket)) {
                mitBlueMap.add(quelle.getFileName().toString());
            }
        }
        assertEquals(List.of(), mitBlueMap, "das Plugin haengt wieder an BlueMap");
        String pluginYml;
        try (var strom = getClass().getResourceAsStream("/plugin.yml")) {
            assertNotNull(strom, "plugin.yml liegt nicht im Klassenpfad");
            pluginYml = new String(strom.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException fehler) {
            throw new java.io.UncheckedIOException(fehler);
        }
        assertFalse(pluginYml.contains("depend"),
                "die plugin.yml nennt wieder ein Plugin als (soft)depend");

        String plugin = plugintext();
        assertEquals(1, Quellen.zaehle(plugin, "Stadtkarte.melde("), "eine Karte");
        assertEquals(1, Quellen.zaehle(plugin, "new Kartenlauf("), "ein Lauf");
        String karte = String.join(" ",
                koerper(plugin, "private void richteKarteEin(").split("\\s+"));
        int gemeldet = karte.indexOf("kartenziel = Stadtkarte.melde(this,"
                + " welten.get(freistadtwelt));");
        assertTrue(gemeldet >= 0, "die Karte entsteht nicht als Datei-Karte der"
                + " Freistaedtewelt: " + karte);
        assertTrue(karte.contains("\"AUS - muenzhaus.kosmetik.karte.an ist false,"
                        + " Stadtschmuck ist\" + \" darum nicht zu kaufen\""),
                "die Startzeile sagt bei karte.an: false nicht, dass Stadtschmuck dann nicht"
                        + " zu kaufen ist");
        int lauf = karte.indexOf("kartenlauf = new Kartenlauf(freistadtbuch, kosmetikablage,"
                + " () -> wirtschaft.werte().muenzhaus().kosmetik(), sprache, kartenziel,"
                + " weltschluessel(freistadtwelt), getLogger());");
        assertTrue(lauf > gemeldet, "der Lauf bekommt nicht Buch, Ablage, die GELTENDE"
                + " Kosmetik, Sprache, DAS Ziel und den Weltschluessel - oder entsteht vor"
                + " der Karte");
        int erst = karte.indexOf("getServer().getScheduler().runTask(this, () -> {"
                + " if (kartenlauf != null) { kartenlauf.jetzt(true); } });");
        assertTrue(erst > lauf, "der erste Stand nach dem Start geht nicht ERZWUNGEN im"
                + " Hauptfaden hinaus");

        int haus = plugin.indexOf("new Kosmetikhaus(");
        String meldung = argumenttext(plugin, haus + "new Kosmetikhaus(".length(), false);
        assertTrue(meldung.contains("art.traeger() == Kosmetikart.Traeger.STADT"
                        + " && kartenlauf != null) { kartenlauf.jetzt(false);"),
                "der Kosmetikwandel ruft den Kartenlauf nicht fuer Stadtschmuck: " + meldung);
        // [R3, K7-Fund 4] OHNE KARTE KEIN STADTSCHMUCK ZU KAUFEN: Das Haus bekommt die
        // LIVE-Frage an das Ziel - das FELD beim Aufruf gelesen (es entsteht erst in
        // richteKarteEin und bleibt ohne BlueMap null). Der Riegel im Haus hat seine
        // Proben; ohne diesen Anschluss waere er unsichtbar wirkungslos.
        //
        // [R4, Entscheidung] UND OHNE EINGESCHALTETE KARTE AUCH NICHT: Mit karte.an: false
        // nimmt der Lauf die Ebene von der Karte, gekaufter Schmuck waere unsichtbar. Der
        // Riegel bleibt der eine im Haus; nur sein Zustand fragt jetzt zusaetzlich den
        // Schalter - aus den GELTENDEN Werten, also nach /freimarken neuladen die neuen.
        // Was die Methode rechnet, halten die Proben 39af/39ag in MarkBefehlTest; hier
        // steht nur, dass das Plugin genau sie mit genau diesen Werten hereingibt.
        assertTrue(meldung.endsWith("uhr::instant, () -> Kartenziel.stadtschmuckSichtbar("
                        + "wirtschaft.werte().muenzhaus().kosmetik().karte(), kartenziel)"),
                "das Kosmetikhaus fragt nicht live den Schalter karte.an UND das Ziel der"
                        + " Karte - dann verkauft es Stadtschmuck, den keine Karte zeigt: "
                        + meldung);
        assertEquals(1, Quellen.zaehle(plugin, "Kartenziel.stadtschmuckSichtbar("),
                "genau eine Frage nach dem Stadtschmuck - eine zweite liefe auseinander");
        // Und die config.yml sagt es - nicht mehr das Gegenteil aus R3.
        String config;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertNotNull(strom, "config.yml liegt nicht im Klassenpfad");
            config = new String(strom.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException fehler) {
            throw new java.io.UncheckedIOException(fehler);
        }
        int kartenkopf = config.indexOf("    # DIE FREISTAEDTE AUF DER KARTE (BlueMap)");
        int kartenteil = config.indexOf("    karte:", kartenkopf);
        assertTrue(kartenkopf >= 0 && kartenteil > kartenkopf, "der Kopf von"
                + " muenzhaus.kosmetik.karte ist nicht zu finden - dann prueft das nichts");
        String kartensatz = String.join(" ", config.substring(kartenkopf, kartenteil)
                .replace("#", " ").split("\\s+"));
        assertTrue(kartensatz.contains("MIT an: false IST STADTSCHMUCK EBENFALLS NICHT ZU"
                        + " KAUFEN - die Karte zeigt ihn dann nicht; mit an: true und dem"
                        + " naechsten /freimarken neuladen ist er wieder zu kaufen"),
                "die config.yml sagt nicht, dass an: false den Kauf von Stadtschmuck"
                        + " sperrt: " + kartensatz);
        assertFalse(kartensatz.contains("an: false hier aendert daran nichts"),
                "der Satz aus R3 - an: false sperrte damals nicht: " + kartensatz);

        // 4. DAS NEULADEN schreibt die Karte erzwungen - NACH Wirtschaft und Sprache.
        String neuladen = String.join(" ",
                koerper(plugin, "private void neulade(").split("\\s+"));
        int karteNeu = neuladen.indexOf("if (kartenlauf != null) { kartenlauf.jetzt(true); }");
        assertTrue(karteNeu > neuladen.indexOf("wirtschaftAntwort(empfaenger, wer);")
                        && karteNeu > neuladen.indexOf("sprachAntwort(empfaenger, wer);"),
                "neulade schreibt die Karte nicht erzwungen NACH Wirtschaft und Sprache");

        // 5. DAS ABSCHALTEN meldet bei BlueMap ab - im Fang, vor dem Schliessen der
        // Datenbank. Sonst riefe BlueMap beim naechsten eigenen Start in ein
        // abgeschaltetes Plugin.
        String ende = koerper(plugin, "public void onDisable(");
        int beendet = ende.indexOf("kartenziel.beende()");
        assertTrue(beendet >= 0, "onDisable beendet die Karte nicht");
        int abVersuch = ende.lastIndexOf("try {", beendet);
        int abFang = ende.indexOf("} catch (", beendet);
        assertTrue(abVersuch >= 0 && ende.lastIndexOf("} catch (", beendet) < abVersuch
                        && ende.startsWith("} catch (RuntimeException | LinkageError ", abFang),
                "kartenziel.beende() steht nicht in einem Versuch, der RuntimeException UND"
                        + " LinkageError faengt");
        assertTrue(ende.indexOf("datenbank.close()") > abFang,
                "die Karte wird erst NACH dem Schliessen der Datenbank beendet");
    }

    @Test
    @DisplayName("31ey - in den Handelsklassen wird kein Gegenstand veraendert, keiner von Bukkit verteilt und keine Wanduhr gefragt")
    void handelVeraendertKeinenGegenstand() {
        // Was Bukkit aus einem Rucksack gibt, ist der echte Gegenstand. Gesetzt wird genau das
        // Gerechnete; eine zweite Verteilung daneben koennte anders rechnen.
        // Und die Zeit kommt herein: Nach einem Haenger waere die Sperre nach der Wanduhr
        // vorbei, bevor der andere die Aenderung sieht.
        var dateien = Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().startsWith("Handel"))
                .toList();
        assertEquals(12, dateien.size(), "die Handelsklassen: " + dateien);
        var treffer = new java.util.TreeSet<String>();
        for (var datei : dateien) {
            for (String tat : List.of("setAmount(", "addItem(", "removeItem(", ".subtract(",
                    ".add(1", "setItemMeta(", "editMeta(", "nanoTime", "currentTimeMillis",
                    "Instant", "Clock")) {
                if (Quellen.text(datei).contains(tat)) {
                    treffer.add(datei.getFileName() + " " + tat);
                }
            }
        }
        assertEquals(Set.of(), treffer);
    }

    @Test
    @DisplayName("31ez - der direkte Handel ist verdrahtet: Wache, EINE Kasse, Abschalten")
    void handelIstVerdrahtet() {
        String plugin = plugintext();
        String bau = String.join(" ", methodentext("richteHandelEin").split("\\s+"));
        // Ohne die Wache waeren die Kopien im Fenster Gegenstaende zum Mitnehmen.
        assertTrue(bau.contains("registerEvents(new Handelswache(handelsfenster, vollzug,"
                + " anfragen, spaeter, takte), this)"), bau);
        // EINE Uhr aus gelaufenen Takten fuer Fenster, Befehl, Uebergabe und Wache.
        assertTrue(bau.contains("LongSupplier takte = () -> TimeUnit.MILLISECONDS.toNanos(50L"
                + " * getServer().getCurrentTick());"), bau);
        assertEquals(4, Quellen.zaehle(bau, ", takte)") + Quellen.zaehle(bau, ", takte, "), bau);
        assertFalse(bau.contains("nanoTime"), bau);
        // In der Kasse steht der offene Fall: Uebergabe, Takt und Abschalten sehen denselben.
        // Gemerkt wird er nur, wo auch das Geld einen Neustart uebersteht.
        assertEquals(2, Quellen.zaehle(plugin, "new Handelskasse("));
        assertTrue(bau.contains("handelskasse = datenbank == null ? new"
                + " Handelskasse(kasse, zug, Handelskasse.Merker.keiner(), Optional.empty())"
                + " : new Handelskasse(kasse, zug, datei, datei.lies());"), bau);
        assertTrue(bau.contains("handelsklaerung.imTakt();"), bau);
        assertTrue(bau.contains("new Handelsklaerung(handelskasse,"), bau);
        assertTrue(bau.contains("handelskasse, handelsklaerung, handelsfenster,"), bau);
        assertTrue(plugin.contains("handelskasse, handelsklaerung::aussicht,"),
                "die Kistenshops handeln mit DERSELBEN Kasse");
        // Die Werte werden beim Gebrauch gefragt, sonst wirkte ein Neuladen nicht.
        assertEquals(3, Quellen.zaehle(bau, "() -> wirtschaft.werte().spielerhandel()"));
        assertEquals(2, Quellen.zaehle(plugin,
                "() -> wirtschaft.werte().spielerhandel().anfrageSekunden()"),
                "/handel und /tpa");

        String ende = koerper(plugin, "public void onDisable(");
        int fenster = ende.indexOf("handelsfenster.brichAllesAb(getServer().getOnlinePlayers())");
        assertTrue(fenster >= 0 && fenster < ende.indexOf("aufwaermzeit.brichAllesAb()"),
                "die Handelsfenster gehen beim Abschalten nicht ZUERST zu");
        int klaerung = ende.indexOf("handelsklaerung.beende()");
        assertTrue(klaerung >= 0 && klaerung < ende.indexOf("datenbank.close()"),
                "ein offener Handel wird nicht geklaert, solange die Datenbank offen ist");
        for (int stelle : List.of(fenster, klaerung)) {
            assertTrue(ende.startsWith("} catch (RuntimeException | LinkageError ",
                    ende.indexOf("} catch (", stelle)), "ohne Fang bliebe der Rest liegen");
        }
    }

    @Test
    @DisplayName("31wa - /weg ist verdrahtet: Datei beim Start, Zuhoerer, Zeitgeber, Befehl, Abschalten")
    void wegIstVerdrahtet() {
        String plugin = plugintext();
        // Ohne diese Zeilen gaebe es keine Ziele, keine Spur und keinen Befehl - und kein
        // Probenlauf merkte es, denn der Takt laeuft nur im Server.
        assertTrue(plugin.contains("Wegliste.ausDatei(new java.io.File(getDataFolder(),"
                + " Wegliste.DATEI))"), "wegweiser.yml wird nirgends gelesen");
        assertTrue(plugin.contains("wegfuehrung = new Wegfuehrung(wegziele.ziele(),"),
                "die Wegfuehrung wird nicht aus den gelesenen Zielen gebaut");
        assertTrue(plugin.contains("registerEvents(wegfuehrung, this)"),
                "ohne Zuhoerer bliebe ein Weg nach dem Verlassen liegen");
        assertTrue(plugin.contains("runTaskTimer(this, wegfuehrung::imTakt,"),
                "ohne Zeitgeber gibt es nie eine Spur");
        assertTrue(plugin.contains("verzeichnis.register(wegBefehle.weg(),"),
                "der Befehl wird nicht angemeldet");
        String ende = koerper(plugin, "public void onDisable(");
        assertTrue(ende.contains("wegfuehrung.allesAus()"),
                "beim Abschalten blieben die Anzeigen stehen");
        assertTrue(ende.indexOf("wegfuehrung.allesAus()")
                        < ende.indexOf("rundgangsfuehrung.allesAus()"),
                "erst die Wege, dann der Rundgang");
    }

    @Test
    @DisplayName("31fa - der Kalender ist verdrahtet: Ablage, Wache, Markkasse im Zug, Stummschaltung")
    void kalenderIstVerdrahtet() {
        String plugin = String.join(" ", plugintext().split("\\s+"));
        for (String teil : List.of(
                "terminablage = new SpeicherTermine();",
                "terminablage = new MariaTermine(datenbank);",
                "registerEvents(terminwache, this)",
                "handelsklaerung, terminwache, chroniklauf, berichtslauf, renntakt,"
                        + " wirtschaft, getLogger());",
                "new Terminbuch(terminablage, chronikablage, kasse, zug,"
                        + " () -> wirtschaft.werte().kalender(),"
                        + " () -> wirtschaft.werte().zeit().zone())",
                // Ein erfundener Name bekaeme sonst ein Konto mit Geld darauf.
                "Spielername::von, Spielername::kennungAuchAbwesend, (wer, name) ->"
                        + " strafwache.absageFuerChat(wer, name),")) {
            assertEquals(1, Quellen.zaehle(plugin, teil), teil);
        }
    }

    @Test
    @DisplayName("31fb - Chronik und Wirtschaftsbericht sind verdrahtet, beide Welten mit ihrem SCHLUESSEL")
    void chronikUndBerichtSindVerdrahtet() {
        String plugin = String.join(" ", plugintext().split("\\s+"));
        for (String teil : List.of(
                "chronikablage = new SpeicherChronik();",
                "chronikablage = new MariaChronik(datenbank);",
                "berichtsablage = new SpeicherBericht();",
                "zug = new Datenbankzug(datenbank, besitz, grundstuecksablage); zug ="
                        + " datenbankzug; berichtsablage = new MariaBericht(datenbank, zug);",
                // Sonst behielte eine Wolkeninsel nach einem gescheiterten Zug Biom und
                // Herausforderung, die es nie gab.
                "datenbankzug.leertAuch(wolkenstaende::leeren);",
                // Mit den Namen aus der config.yml waere jede Liste leer, ohne Wurf und ohne
                // Protokollzeile.
                "new Chroniklauf(chronikablage, lager, weltschluessel(freistadtwelt),"
                        + " terminablage, wettbewerbsablage, () -> wolkenpflege == null ?"
                        + " List.of() : wolkenpflege.punkte().rangliste("
                        + "weltschluessel(wolkenwelt), 1),",
                "new Berichtslauf(berichtsablage, () -> shopablage.istGefuellt() ?"
                        + " shopablage.alle() : List.of(), Shopware::gegenstand,",
                "new ChronikBefehle(chronikablage, wirtschaft, sprache, Spielername::von,")) {
            assertEquals(1, Quellen.zaehle(plugin, teil), teil);
        }
    }
}
