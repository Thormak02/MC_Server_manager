package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Besitzbuch;
import de.freimarken.kern.Buchung;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Muenzhaus;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Preisstaffel;
import de.freimarken.kern.Rasterplan;
import de.freimarken.kern.Richtung;
import de.freimarken.kern.Vorrat;
import de.freimarken.kern.Wechselbuch;
import de.freimarken.kern.Wechselwerte;
import de.freimarken.kern.Wirtschaftsstand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Collection;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Die Befehle rund um Parzellen: nehmen, ansehen, Mitbauer, aufgeben.
 *
 * <p>Die Befehle entscheiden nichts. Sie lesen ab, wo der Spieler steht, fragen das
 * {@link Besitzbuch} und tragen die Antwort vor. Jede Regel - Preis, Obergrenze, wer was
 * darf - liegt im Kern und ist dort ohne Server geprueft.
 */
final class ParzellenBefehle {

    /** Mit diesem Recht und einer Zahl dahinter steigt die Obergrenze: {@code .4}, {@code .16}. */
    private static final String RECHT_ANZAHL = "freimarken.parzellen.";

    /** Dasselbe fuer die Felderzahl einer Gruppe: {@code freimarken.gruppe.4}. */
    private static final String RECHT_GRUPPE = "freimarken.gruppe.";

    /** Wie viele Buchungen {@code /mark verlauf} zeigt. */
    private static final int VERLAUF_ZEILEN = 10;

    /**
     * Ein ZUSCHLAG auf die Parzellenzahl: {@code freimarken.extra.parzellen.2}.
     *
     * <p>Dafuer sind die kaufbaren Raenge da. Als zweite absolute Zahl waere eine
     * Mitgliedschaft eine Abkuerzung: Wer am ersten Tag zahlt, haette sofort so viele
     * Parzellen wie jemand mit vierzig Spielstunden, und die erspielte Leiter waere
     * nebensaechlich. Als Zuschlag kommt sie auf das drauf, was er sich erspielt hat -
     * sie belohnt also genau die, die ohnehin viel spielen.
     *
     * <p>Eigener Anfang und nicht {@code freimarken.parzellen.extra.}: Sonst faengt das
     * Recht mit dem Text des anderen an, und die Auswertung dort haengt allein daran,
     * dass "extra.2" sich nicht als Zahl lesen laesst. Das ist kein Riegel, das ist Glueck.
     */
    private static final String RECHT_EXTRA_ANZAHL = "freimarken.extra.parzellen.";

    /** Derselbe Zuschlag fuer die Felderzahl: {@code freimarken.extra.gruppe.1}. */
    private static final String RECHT_EXTRA_GRUPPE = "freimarken.extra.gruppe.";

    private final Besitzbuch buch;

    /** Die Welt, in der Bloecke stehen - fuer das Fuellen und Zurueckbauen des Weges. */
    private final World markstadt;

    /** Die Welt als Schluesseltext - aus demselben Grund wie in {@link Schutzwache}. */
    private final String welt;

    private final Wegbau wegbau;

    /**
     * Die Schlange aller Bodenarbeit [F37] - der Takt kommt aus {@code FreimarkenPlugin}
     * ({@link #bodenTakt}), das Leerlaufen beim Abschalten ebenso ({@link #bodenLeerlaufen}).
     */
    private final Bodenlauf bodenlauf;
    private final Logger protokoll;

    /**
     * Woher die Obergrenzen, die Preise und der Werbetext kommen.
     *
     * <p>Alle drei werden erst beim Befehl gebraucht, und niemand sonst haelt sie - also
     * ist das Holen beim Gebrauch der Eingriff an genau einer Stelle. Vorher standen die
     * Zahlen als {@code final}-Felder hier und waren damit bis zum Neustart eingefroren;
     * ein neu gebautes {@code ParzellenBefehle} haette nichts geholfen, weil die Knoten
     * des Befehlsbaums weiter auf das alte Objekt zeigen.
     *
     * <p>Die Rangwerbung steht ebenfalls dort: Was ein Spieler tun muss, um mehr zu
     * duerfen, weiss nur der Server. Ein eingebauter Hinweis auf einen Shop, den es dort
     * nicht gibt, waere schlechter als gar keiner.
     */
    private final Wirtschaftsstand wirtschaft;

    /**
     * Wie lange ein Spieler zwischen zwei Abschaetzungen warten muss.
     *
     * <p>Drei Sekunden sind im normalen Gebrauch unsichtbar: Wer die Warnung liest und
     * dann bestaetigt, braucht sie kein zweites Mal. Wer die Taste gedrueckt haelt,
     * merkt es - und genau darum geht es.
     */
    private static final Duration ZWISCHEN_ZWEI_ABSCHAETZUNGEN = Duration.ofSeconds(3);

    private final Abklingzeit abschaetzungen = new Abklingzeit(ZWISCHEN_ZWEI_ABSCHAETZUNGEN);

    /**
     * Die Saetze dieses Plugins - verdrahtet, bevor der erste Satz umzieht.
     *
     * <p>Warum alle elf Sender dieses Feld in EINEM Zug bekommen und nicht je
     * Bauschritt, steht dort, wo sie gebaut werden: {@code FreimarkenPlugin.onEnable}.
     */
    private final Sprache sprache;

    /**
     * Woher die Bonuszeile von {@code /mark} kommt [Teil H].
     *
     * <p>Eine Naht und keine Abhaengigkeit auf {@code Tagesbonus}: Diese Klasse ist die
     * groesste des Plugins und hat mit dem Bonus nichts zu tun - sie zeigt eine Zeile, die
     * woanders entsteht. Dieselbe Entscheidung wie bei {@code Verdienstwache.Taktquelle}.
     *
     * <p>Darf {@code null} geben, und das heisst: Die Datenbank hat die Serie nicht
     * hergegeben. Dann schweigt {@code /mark} ueber den Bonus statt eine Absage zu
     * zeigen - gefragt war nach dem Guthaben, und das steht schon da.
     */
    interface Bonusauskunft {
        Component zeileFuer(UUID wer);
    }

    private final Bonusauskunft bonusauskunft;

    /**
     * Die Wechselstube hinter {@code /mark tauschen} [Teil F].
     *
     * <p>Sie liegt hier und bekommt keinen eigenen Befehl, und das stand schon vor ihr in
     * dieser Datei: "Zwei Befehle, die denselben Stand zeigen, laufen eines Tages
     * auseinander." Plan 11.1 nennt den Zweig ausdruecklich - {@code /konto tauschen} -,
     * und {@code /mark} ist dieses Konto.
     */
    private final Wechselbuch wechselbuch;

    /**
     * Das Muenzhaus hinter {@code /mark muenzhaus} [Teil G].
     *
     * <p>Es liegt hier und bekommt keinen eigenen Befehl, aus demselben Grund wie die
     * Wechselstube: "Zwei Befehle, die denselben Stand zeigen, laufen eines Tages
     * auseinander." Das Muenzhaus IST die Bank (Plan 2.1 - Kontostand, Verlauf, Wechsel,
     * Wechseldeckel), und {@code /mark} ist dieses Konto.
     */
    private final Muenzhaus muenzhaus;

    /**
     * Was ein Spieler traegt - die Naht zum Inventar [Teil G].
     *
     * <p>Eine Naht und keine Abhaengigkeit auf {@code Vorratshand}, wie bei
     * {@code WolkeBefehle}: Dahinter liegt {@code Material.getMaxStackSize}, und das
     * greift in Minecrafts Verzeichnis - GEMESSEN am 20.11.2026 wirft es ohne laufenden
     * Server ("No RegistryAccess implementation found"). Mit der Naht laeuft der ganze
     * Kaufzweig durch eine Probe, auch der teuerste Fall: der volle Rucksack.
     */
    private final Function<Player, Vorrat> vorrat;

    /**
     * Die Kosmetik im Muenzhaus [Plan 15 Zeile 18a] - gebaut aus DIESEM Muenzhaus.
     *
     * <p>Kein eigener Befehl und kein eigenes Recht: Gekauft wird im Muenzhaus, mit
     * demselben {@code /mark muenzhaus kaufen}. Welcher Weg einen Posten nimmt, entscheidet
     * {@link Kosmetikhaus#kennt} - der Katalog laeuft unveraendert weiter.
     */
    private final Kosmetikhaus kosmetikhaus;

    /**
     * Die Freistadt, in der ein Spieler steht - die Naht fuer den Stadtschmuck.
     *
     * <p>Eine Naht und keine Abhaengigkeit auf das Freistadtbuch: Das entsteht im Plugin
     * erst nach diesen Befehlen, und ohne Freistaedtewelt gibt es keines. Gefragt wird bei
     * JEDEM Aufruf des Kosmetikhauses und an genau dieses weitergegeben - nie ein leeres
     * {@code Optional}, sonst waere Stadtschmuck still unkaufbar.
     */
    private final Function<Player, Optional<Parzelle>> stadtHier;

    /**
     * Ob das eigene Pferd Lederruestung traegt [09.12.2026, C16] - fuer den Decken-Hinweis.
     * Ab Werk ja (kein Hinweis); das Plugin setzt die Stallfrage in richteBahnCEin, eine
     * Quelltextzusage haelt den Aufruf.
     */
    private volatile java.util.function.Predicate<UUID> traegtLeder = wer -> true;

    /** Die Stallfrage fuer den Decken-Hinweis hereingeben - einmal beim Start [C16]. */
    void gibLederfrage(java.util.function.Predicate<UUID> frage) {
        if (frage == null) {
            throw new IllegalArgumentException("Ohne Frage heisst: kein Hinweis");
        }
        this.traegtLeder = frage;
    }

    ParzellenBefehle(Besitzbuch buch, World markstadt, Wirtschaftsstand wirtschaft,
                     Logger protokoll, Sprache sprache, Bonusauskunft bonusauskunft,
                     Wechselbuch wechselbuch, Muenzhaus muenzhaus,
                     Function<Player, Vorrat> vorrat, Kosmetikhaus kosmetikhaus,
                     Function<Player, Optional<Parzelle>> stadtHier) {
        this.sprache = sprache;
        this.bonusauskunft = bonusauskunft;
        this.wechselbuch = wechselbuch;
        this.muenzhaus = muenzhaus;
        this.vorrat = vorrat;
        this.kosmetikhaus = kosmetikhaus;
        this.stadtHier = stadtHier;
        this.buch = buch;
        this.markstadt = markstadt;
        // Aus der Welt gelesen und nicht daneben uebergeben: Zwei Angaben fuer dieselbe
        // Welt koennen auseinanderlaufen, und der Fehler faellt erst auf, wenn ein Befehl
        // in der Ablage nichts findet, obwohl der Spieler richtig steht.
        this.welt = markstadt.key().asString();
        this.wegbau = new Wegbau(buch.plan(), new Weltgriff.AufDerWelt(markstadt));
        this.bodenlauf = new Bodenlauf(wegbau, protokoll);
        this.wirtschaft = wirtschaft;
        this.protokoll = protokoll;
    }

    // --- Anmeldung -------------------------------------------------------------

    LiteralCommandNode<CommandSourceStack> parzelle() {
        return Commands.literal("parzelle")
                .requires(quelle -> quelle.getExecutor() instanceof Player)
                .executes(fuerParzelle(this::zeigeInfo))
                .then(Commands.literal("info").executes(fuerParzelle(this::zeigeInfo)))
                .then(Commands.literal("nehmen").executes(fuerParzelle(this::nehmen)))
                .then(Commands.literal(Grundwahl.HEIM)
                        .executes(fuerParzelle(wer -> mitWahl(wer, w -> w.heim(wer, grund()))))
                        .then(Commands.argument("x", IntegerArgumentType.integer())
                                .then(Commands.argument("z", IntegerArgumentType.integer())
                                        .executes(z -> gesperrt(z) ? Command.SINGLE_SUCCESS
                                                : mitNummer(z, (wer, px, pz) -> mitWahl(wer,
                                                        w -> w.heim(wer, grund(), px, pz)))))))
                .then(Commands.literal(Grundwahl.ZUFALL)
                        .executes(fuerParzelle(wer -> mitWahl(wer, w -> w.frage(wer, grund()))))
                        // Anzahl und Preis aus der Frage: siehe Grundwahl.
                        .then(Commands.literal(Grundwahl.BESTAETIGEN)
                                .then(Commands.argument("anzahl", IntegerArgumentType.integer(0))
                                        .then(Commands.argument("preis",
                                                        LongArgumentType.longArg(0L))
                                                .executes(z -> fuerParzelle(wer -> mitWahl(wer,
                                                        w -> w.nimm(wer, grund(),
                                                                IntegerArgumentType.getInteger(
                                                                        z, "anzahl"),
                                                                LongArgumentType.getLong(
                                                                        z, "preis"))))
                                                        .run(z))))))
                .then(Commands.literal("liste").executes(fuerParzelle(this::zeigeListe)))
                .then(Commands.literal("mitbauer")
                        .executes(fuerParzelle(this::zeigeMitbauer))
                        .then(Commands.literal("hinzu")
                                .then(anwesendeNamen()
                                        .executes(z -> gesperrt(z) ? Command.SINGLE_SUCCESS : mitOrtUndName(z, this::mitbauerHinzu))))
                        // Eigener Vorschlagsgeber: Zum Austragen sind die Namen auf der
                        // Parzelle gefragt, nicht die aller Anwesenden.
                        .then(Commands.literal("weg")
                                .then(mitbauerNamen()
                                        .executes(z -> gesperrt(z) ? Command.SINGLE_SUCCESS : mitOrtUndName(z, this::mitbauerWeg)))))
                .then(Commands.literal("aufgeben")
                        .executes(fuerParzelle(this::warneVorAufgeben))
                        // Das zweite Wort ist die Sicherung. Aufgeben zahlt nichts zurueck,
                        // und ein Vertipper darf keine bezahlte Parzelle kosten.
                        //
                        // Die Nummer gehoert mit in den Befehl: Ohne sie gab "bestaetigen"
                        // die Parzelle auf, auf der der Spieler JETZT steht - ein Schritt
                        // ueber den Weg zwischen Warnung und Bestaetigung kostete die
                        // falsche, und zurueck gibt es nichts. Die Warnung schreibt die
                        // Nummer vor, und hier muss sie wieder auftauchen.
                        .then(Commands.literal("bestaetigen")
                                .then(Commands.argument("x", IntegerArgumentType.integer())
                                        .then(Commands.argument("z",
                                                        IntegerArgumentType.integer())
                                                .executes(z -> gesperrt(z) ? Command.SINGLE_SUCCESS : mitNummer(z,
                                                        this::aufgeben))))))
                .then(zusammenlegenZweig())
                .then(Commands.literal("auftrennen")
                        // Ohne weiteres Wort loest sich das Feld heraus, auf dem der
                        // Spieler steht. Das ist der haeufige Fall: Wer vier Felder
                        // verbunden hat und eines abgeben will, will nicht alle Wege
                        // dazwischen verlieren und dreimal neu zusammenlegen.
                        .executes(fuerParzelle(this::warneVorHerausloesen))
                        // Zweites Wort und Nummer wie beim Aufgeben: Auftrennen raeumt den
                        // Weg, und was dort stand, ist danach weg.
                        .then(Commands.literal("bestaetigen")
                                .then(Commands.argument("x", IntegerArgumentType.integer())
                                        .then(Commands.argument("z",
                                                        IntegerArgumentType.integer())
                                                .executes(z -> gesperrt(z) ? Command.SINGLE_SUCCESS : mitNummer(z,
                                                        this::herausloesen)))))
                        // Bei grossen Fugen zaehlt die Abschaetzung erst auf Wunsch [F37].
                        .then(Commands.literal("abschaetzen")
                                .executes(fuerParzelle(spieler ->
                                        warneVorHerausloesen(spieler, true))))
                        .then(Commands.literal("alles")
                                .executes(fuerParzelle(this::warneVorAuftrennen))
                                .then(Commands.literal("abschaetzen")
                                        .executes(fuerParzelle(spieler ->
                                                warneVorAuftrennen(spieler, true))))
                                .then(Commands.literal("bestaetigen")
                                        .then(Commands.argument("x",
                                                        IntegerArgumentType.integer())
                                                .then(Commands.argument("z",
                                                                IntegerArgumentType.integer())
                                                        .executes(z -> gesperrt(z) ? Command.SINGLE_SUCCESS : mitNummer(z,
                                                                this::auftrennen)))))))
                .build();
    }

    LiteralCommandNode<CommandSourceStack> mark() {
        return Commands.literal("mark")
                .requires(quelle -> quelle.getExecutor() instanceof Player)
                .executes(fuerSpieler(spieler -> markZeilen(sprache,
                        buch.kasse().guthaben(spieler.getUniqueId()),
                        bonusauskunft.zeileFuer(spieler.getUniqueId()))
                        .forEach(spieler::sendMessage)))
                // Der Verlauf haengt am vorhandenen /mark und bekommt keinen eigenen
                // Befehl: Zwei Befehle, die denselben Stand zeigen, laufen eines Tages
                // auseinander. Mit /konto (Plan 11.1: zahlen, tauschen) wird /mark sein
                // Zweitname, und beide holen Stand und Verlauf aus derselben Methode.
                .then(Commands.literal("verlauf")
                        .executes(fuerSpieler(this::zeigeVerlauf)))
                .then(tauschZweig())
                .then(muenzhausZweig())
                .build();
    }

    /**
     * Der Zweig {@code /mark tauschen} - die Tafel und die zwei Richtungen.
     *
     * <p><b>Das Wort allein zeigt die TAFEL und tauscht nichts.</b> Ein Tausch ohne Zahl
     * waere eine Vermutung darueber, wie viele einer meint - und hier bewegt jeder Ruf
     * Geld.
     *
     * <p><b>Die Anzahl ist in GOLDMARK, in beiden Richtungen</b>, und die Grenzen stehen
     * im Befehlsbaum: Der Client markiert eine 0 oder eine zu grosse Zahl rot, bevor sie
     * den Server erreicht. Darum darf {@code Wechselbuch} bei einer unmoeglichen Anzahl
     * werfen - sie kann aus diesem Zweig nicht kommen.
     *
     * <p>{@code kaufen} und {@code verkaufen} und nicht ein Wort fuer die Richtung: Was
     * ein Spieler tippt, soll sagen, was mit seiner Goldmark passiert. "tauschen mark 5"
     * hiesse fuenf Goldmark gegen Mark - und laese sich genauso gut umgekehrt.
     */
    private LiteralArgumentBuilder<CommandSourceStack> tauschZweig() {
        return Commands.literal("tauschen")
                .executes(fuerSpieler(this::zeigeTauschtafel))
                // JEDES Literal mit Untersaetzen traegt ein eigenes .executes - und diese
                // zwei bekamen es am 20.11.2026 nachgetragen, als FUND des Muenzhauses:
                // Ein passendes Literal verdeckt in Brigadier jedes Geschwister
                // vollstaendig, also endete "/mark tauschen kaufen" ohne Zahl in
                // Brigadiers englischem "Unknown or incomplete command" - statt in der
                // Tafel, auf der steht, was als naechstes Wort gefragt ist.
                .then(Commands.literal("kaufen")
                        .executes(fuerSpieler(this::zeigeTauschtafel))
                        .then(anzahlGoldmark()
                                .executes(z -> mitAnzahl(z, this::kaufeGoldmark))))
                .then(Commands.literal("verkaufen")
                        .executes(fuerSpieler(this::zeigeTauschtafel))
                        .then(anzahlGoldmark()
                                .executes(z -> mitAnzahl(z, this::verkaufeGoldmark))));
    }

    /**
     * Der Zweig {@code /mark muenzhaus} - die Tafel, der Verlauf und der Kauf.
     *
     * <p><b>Das Wort allein zeigt die TAFEL</b>: Kontostand, die Kurse, den sichtbaren
     * Wechseldeckel und den Katalog. Das ist der ORT, den Plan 2.1 nennt - im Chat, denn
     * eine Anzeige auf einem Block gibt es in diesem Plugin nirgends.
     *
     * <p><b>Der Kauf hat zwei Stufen</b>, wie {@code /beruf verlassen} und
     * {@code /freistadt gruenden}: {@code kaufen <posten>} zeigt Preis, Inhalt und den
     * Stand danach, und erst {@code kaufen <posten> bestaetigen} bucht. Der Posten wird
     * getippt, er kostet Goldmark, und verkauft wird hier nichts.
     *
     * <p><b>Der Postenname ist ein freies Wort</b> ({@code StringArgumentType.word()}) und
     * kein Argumenttyp, der das Muster prueft. Das ist Absicht: So erreicht ein Tippfehler
     * den Zweig, und der Spieler liest einen deutschen Satz mit dem, was er geschrieben
     * hat - statt einer roten englischen Zeile von Brigadier.
     *
     * <p><b>Die Kosmetik haengt hier mit</b> [Plan 15 Zeile 18a] - kein neuer Befehl, kein
     * neues Recht. {@code kaufen} kauft Katalog UND Kosmetik, {@code kosmetik} zeigt deren
     * Tafel, {@code tragen} und {@code ablegen} legen an und ab. Auf dieser Ebene stehen
     * NUR Literale; ein Literal kann also kein Wortargument verdecken. Und jedes Literal mit
     * Untersaetzen traegt ein eigenes {@code .executes} (die Tafel) - sonst endete
     * "/mark muenzhaus tragen" ohne Namen in Brigadiers englischer Zeile.
     *
     * <p><b>Die Bestaetigung von Stadtschmuck traegt die STADT</b>, wie
     * {@code /parzelle aufgeben bestaetigen} die Nummer: Wer zwei Staedte besitzt, in der
     * einen fragt und in der anderen bestaetigt, kaufte sonst fuer die falsche. Die
     * Rueckfrage schreibt den Namen vor; passt er nicht zum Standort, wird neu gefragt.
     */
    private LiteralArgumentBuilder<CommandSourceStack> muenzhausZweig() {
        return Commands.literal("muenzhaus")
                .executes(fuerSpieler(this::zeigeMuenztafel))
                .then(Commands.literal("verlauf")
                        .executes(fuerSpieler(this::zeigeMuenzverlauf)))
                .then(Commands.literal("kaufen")
                        .executes(fuerSpieler(this::zeigeMuenztafel))
                        .then(postenName()
                                .executes(z -> mitPosten(z, this::frageKauf))
                                .then(Commands.literal("bestaetigen")
                                        .executes(z -> mitPosten(z, this::kaufePosten))
                                        .then(Commands.argument("stadt",
                                                        StringArgumentType.word())
                                                .executes(z -> mitPostenUndStadt(z,
                                                        this::kaufePostenFuerStadt))))))
                .then(Commands.literal("kosmetik")
                        .executes(fuerSpieler(this::zeigeKosmetik)))
                .then(Commands.literal("tragen")
                        .executes(fuerSpieler(this::zeigeKosmetik))
                        .then(kosmetikName()
                                .executes(z -> mitPosten(z, this::trage))))
                .then(Commands.literal("ablegen")
                        .executes(fuerSpieler(this::zeigeKosmetik))
                        .then(kosmetikName()
                                .executes(z -> mitPosten(z, this::lege))));
    }

    /**
     * Der Name eines Postens zum KAUFEN, mit Vorschlag aus den GELTENDEN Werten - Katalog
     * und Kosmetik.
     *
     * <p>Vorgeschlagen werden ALLE Posten und nicht nur die erreichbaren - dieselbe
     * bewusste Abweichung wie bei {@code BerufeBefehle}: Nur die erreichbaren zu nennen
     * hiesse, den Stand des Spielers zu lesen, und Brigadier fragt die Vorschlaege bei
     * JEDEM Tastendruck neu. Mit einer Goldmark- und einer Bedingungsmessung je Buchstabe
     * waere das ein Datenbankzugriff je Buchstabe.
     *
     * <p>Gefragt wird {@code muenzhaus.werte()}, also der laufende Stand - damit wirkt
     * {@code /freimarken neuladen} auch auf die Vervollstaendigung.
     *
     * <p>Ohne die Posten NUR ALS BELOHNUNG [05.12.2026]: Sie werden nicht verkauft, und ein
     * Vorschlag, der in einer Absage endet, ist Laerm.
     */
    private RequiredArgumentBuilder<CommandSourceStack, String> postenName() {
        return Commands.argument("posten", StringArgumentType.word())
                .suggests((zusammenhang, bauer) -> {
                    muenzhaus.werte().schluessel().forEach(bauer::suggest);
                    muenzhaus.werte().kosmetik().kaeuflicheSchluessel()
                            .forEach(bauer::suggest);
                    return bauer.buildFuture();
                });
    }

    /**
     * Der Name eines Postens zum ANLEGEN oder ABLEGEN - nur die Kosmetik.
     *
     * <p>Alle Posten der Kosmetik und nicht nur die gekauften, aus demselben Grund wie
     * bei {@link #postenName}: Was einer besitzt, steht in der Datenbank, und ein
     * Vorschlag fragt sie nie.
     */
    private RequiredArgumentBuilder<CommandSourceStack, String> kosmetikName() {
        return Commands.argument("posten", StringArgumentType.word())
                .suggests((zusammenhang, bauer) -> {
                    muenzhaus.werte().kosmetik().schluessel().forEach(bauer::suggest);
                    return bauer.buildFuture();
                });
    }

    /**
     * Die Tafel des Muenzhauses - mit der Stoerungswache fuer BEIDE Auskuenfte.
     *
     * <p>Die Wache steht in der ZEILEN-Methode und nicht im Zweig, nach der Hausregel von
     * {@link #tauschtafelZeilen}: Sie entscheidet WAS gesendet wird, nicht OB. Und sie
     * fragt beide Auskuenfte - eine halbe Tafel mit dem Katalog, aber ohne den Deckel,
     * waere eine Auskunft, die der naechste Tausch bricht.
     */
    static List<Component> muenzhaustafelZeilen(Sprache sprache,
                                                Optional<Muenzhaus.Tafel> tafel,
                                                Optional<Wechselbuch.Auskunft> auskunft) {
        if (tafel.isEmpty() || auskunft.isEmpty()) {
            return sprache.bau(MarkSatz.MUENZHAUS_GESTOERT, 1L, Einsatz.keine());
        }
        return Muenztext.tafelZeilen(sprache, tafel.get(), auskunft.get());
    }

    /** Der Goldverlauf - dieselbe Wache, derselbe Grund. */
    static List<Component> muenzverlaufZeilen(Sprache sprache,
                                              Optional<Muenzhaus.Konto> konto,
                                              ZoneId zone) {
        if (konto.isEmpty()) {
            return sprache.bau(MarkSatz.MUENZHAUS_GESTOERT, 1L, Einsatz.keine());
        }
        return Muenztext.verlaufZeilen(sprache, konto.get(), zone);
    }

    /**
     * Die Kosmetiktafel - dieselbe Wache, derselbe Grund.
     *
     * <p>Eine leere Tafel ist ein BLICK, der gescheitert ist: Gelesen wurde nur, also ist
     * wirklich nichts passiert, und der Satz der Muenzhaustafel sagt genau das.
     *
     * @param verkauft ob das Muenzhaus verkauft ({@code muenzhaus.an})
     */
    static List<Component> kosmetiktafelZeilen(Sprache sprache,
                                               Optional<Kosmetikhaus.Kosmetiktafel> tafel,
                                               boolean verkauft) {
        if (tafel.isEmpty()) {
            return sprache.bau(MarkSatz.MUENZHAUS_GESTOERT, 1L, Einsatz.keine());
        }
        return Kosmetiktext.tafelZeilen(sprache, tafel.get(), verkauft);
    }

    /**
     * Ob eine Bestaetigung zu dem passt, was die Rueckfrage vorgeschrieben hat [K3-F6].
     *
     * <p><b>Stadtschmuck bestaetigt nur mit dem Namen der Stadt, in der er steht</b> - so,
     * wie {@link KosmetikSatz#FRAGE_STADT} ihn vorschreibt. Wer zwei Staedte besitzt, in A
     * fragt und in B bestaetigt, kaufte sonst fuer B, ohne dass ihm je B genannt wurde.
     * Alles andere bestaetigt nur OHNE Stadtwort, denn so steht es in seiner Rueckfrage.
     * Passt es nicht, wird nicht abgelehnt, sondern NEU GEFRAGT: Der Spieler liest dann
     * die Rueckfrage zu dem Ort, an dem er wirklich steht.
     *
     * @param posten    der Kosmetikposten, leer bei einem Katalogposten
     * @param hier      die Stadt, in der der Spieler steht
     * @param stadtwort was er hinter {@code bestaetigen} getippt hat
     */
    static boolean bestaetigungPasst(Optional<Kosmetikposten> posten,
                                     Optional<Parzelle> hier, Optional<String> stadtwort) {
        boolean stadtschmuck = posten.isPresent()
                && posten.get().art().traeger() == Kosmetikart.Traeger.STADT;
        if (!stadtschmuck) {
            return stadtwort.isEmpty();
        }
        return stadtwort.isPresent() && hier.isPresent()
                && hier.get().name().equals(stadtwort.get().trim()
                        .toLowerCase(java.util.Locale.ROOT));
    }

    /** Die Anzahl Goldmark - mit den Grenzen aus dem Kern, nicht mit eigenen. */
    private static RequiredArgumentBuilder<CommandSourceStack, Integer> anzahlGoldmark() {
        return Commands.argument("anzahl",
                IntegerArgumentType.integer(1, (int) Wechselwerte.HOECHSTE_ANZAHL));
    }

    // --- Die Naht: reine Methoden, die nur Zeilen bauen ------------------------
    //
    // Je Zweig eine Methode, die aus einfachen Werten eine List<Component> baut - ohne
    // Player, ohne Bukkit, ohne Besitzbuch. Der Zweig holt die Werte und sendet die
    // Liste, nichts weiter. Der Grund steht im Projekt schon einmal, im Javadoc von
    // SpielzeitBefehle.sende: "damit eine Probe eine Audience mitschreiben lassen kann:
    // Geprueft ist damit nicht nur, WAS in den Zeilen steht, sondern auch, DASS sie
    // gesendet werden." Dasselbe gilt hier, nur eine Stufe strenger - eine Probe braucht
    // nicht einmal eine Audience.
    //
    // WAS NICHT MITWANDERT: eine Wache, die entscheidet, OB ueberhaupt gesendet wird,
    // bleibt im Zweig (Bauplan 9a und 5). Und was im Zweig teuer ist - ein Blick in die
    // Kasse, in die Ablage oder in die Welt - bleibt dort, wo es heute steht. Sonst
    // aendert sich nicht der Wortlaut, aber der Augenblick, in dem der Spieler ihn liest.
    //
    // Der Parameter "Sprache sprache" steht in jeder Signatur, auch wo die Methode ihn
    // noch nicht braucht: Beim Umzug der Saetze aendert sich dann nur der Rumpf und
    // keine Aufrufstelle.

    /**
     * Der Stand und der Hinweis auf den Verlauf - die zwei Zeilen von {@code /mark}.
     *
     * <p>Der Betrag kommt ueber {@link Sprache#betrag} aus {@code waehrung.betrag} - wie
     * jeder Betrag dieser Datei. Hier stand das Wort hart aus der Hilfsklasse
     * {@code Betraege}, die es seit Bauschritt 8 nicht mehr gibt, und damit
     * trugen die zwei Zeilen desselben Befehls zwei verschiedene Geldwege: Zeile 1 das Wort
     * aus dem Programm, die Verlaufszeile darunter das aus der Datei. Zeichengleich war es
     * nur, solange niemand das Wort aendert - und wer es aendert, liest "25.000 Mark" ueber
     * "(Stand 25.000 FM)".
     *
     * @param guthaben was der Spieler hat, schon aus der Kasse geholt
     */
    static List<Component> markZeilen(Sprache sprache, long guthaben,
                                      Component bonuszeile) {
        List<Component> zeilen = new ArrayList<>(sprache.bau(MarkSatz.STAND, 1L,
                Einsatz.von("betrag", sprache.betrag(guthaben))));
        // Die Bonuszeile ZWISCHEN Stand und Hinweis: Sie gehoert zum Geld und nicht zum
        // Verlauf, und der Hinweis auf /mark verlauf soll die letzte Zeile bleiben.
        //
        // null ist erlaubt und heisst: Die Datenbank hat die Serie nicht hergegeben.
        // Dann schweigt /mark ueber den Bonus, statt eine Absage zu zeigen - gefragt war
        // nach dem Guthaben, und das steht schon da.
        if (bonuszeile != null) {
            zeilen.add(bonuszeile);
        }
        zeilen.addAll(sprache.bau(MarkSatz.VERLAUF_HINWEIS, 1L, Einsatz.keine()));
        return List.copyOf(zeilen);
    }

    /**
     * Die Tafel der Wechselstube - oder die Stoerungszeile.
     *
     * <p>Die Wache auf die leere Auskunft steht hier und nicht im Zweig, weil in BEIDEN
     * Faellen gesendet wird: Sie entscheidet, WAS der Spieler liest, und nicht, OB.
     */
    static List<Component> tauschtafelZeilen(Sprache sprache,
                                             Optional<Wechselbuch.Auskunft> auskunft) {
        if (auskunft.isEmpty()) {
            return sprache.bau(MarkSatz.TAUSCH_GESTOERT, 1L, Einsatz.keine());
        }
        return Tauschtext.tafelZeilen(sprache, auskunft.get());
    }

    /**
     * Der Verlauf: entweder die eine Zeile "noch nichts" oder der Kopf und je Buchung
     * eine Zeile.
     *
     * <p>Die Wache auf die leere Liste steht hier und nicht im Zweig, weil in BEIDEN
     * Faellen gesendet wird - sie entscheidet, WAS der Spieler liest, und nicht, OB.
     */
    static List<Component> verlaufZeilen(Sprache sprache, List<Buchung> buchungen,
                                         ZoneId zone) {
        if (buchungen.isEmpty()) {
            return sprache.bau(MarkSatz.VERLAUF_LEER, 1L, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>(sprache.bau(MarkSatz.VERLAUF_KOPF, 1L,
                Einsatz.keine()));
        // Einzug und Farbe stehen seit dem 04.11.2026 IM Satz mark.verlauf.zeile und
        // nicht mehr hier: Verlaufszeile gibt ein fertiges Component zurueck. Hier stand
        // Component.text("  " + text, GRAY) - zwei Leerzeichen und eine Farbe, die der
        // Betreiber nicht erreichen konnte.
        buchungen.forEach(buchung -> zeilen.add(
                Verlaufszeile.zeile(sprache, buchung, zone, Buchungsgrund.Buch.MARK)));
        return zeilen;
    }

    /**
     * Die letzten Buchungen - aus derselben Kasse, die auch bucht.
     *
     * <p>Zehn Zeilen, nicht mehr: Der Chat hat keine Seitenzahlen, und ein unbegrenzter
     * Verlauf waere auf einem Server, der Monate laeuft, eine Abfrage, die niemand gewollt
     * hat.
     */
    void zeigeVerlauf(Player spieler) {
        // Die EINE Zone des Servers - dieselbe, in der die Tagesgrenze liegt. Hier stand
        // bis zum 03.11.2026 ZoneId.systemDefault(), mit der Zusage, dass die Zone aus der
        // Einstellungsdatei kommt, sobald es sie gibt. Jetzt gibt es sie. Stehengeblieben
        // waere sie eine zweite Quelle: Auf einem Rechner, dessen Systemzone nicht die
        // eingestellte ist, zeigte diese Zeile eine andere Ortszeit als die Tagesgrenze,
        // mit der dieselbe Buchung gezaehlt wurde.
        verlaufZeilen(sprache, buch.kasse().verlauf(spieler.getUniqueId(), VERLAUF_ZEILEN),
                wirtschaft.werte().zeit().zone()).forEach(spieler::sendMessage);
    }

    // --- Die einzelnen Befehle -------------------------------------------------
    //
    // Die Zweige sind paketweit sichtbar und nicht privat, und zwar genau fuer EINE
    // Probe: AufrufstelleTest schreibt mit einer Audience mit und prueft, WELCHE Methode
    // ein Zweig waehlt, WAS er ihr uebergibt und in welcher Reihenfolge er sendet. Die
    // reinen Methoden darunter deckten das nicht - sie werden unmittelbar aufgerufen, und
    // ein vertauschtes Argument oder ein verwechselter Zweig blieb gruen. Wer einen Zweig
    // wieder privat macht, nimmt dieser Probe ihren Griff.

    void zeigeInfo(Player spieler) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        Rasterplan plan = buch.plan();
        int x = ort.getBlockX();
        int z = ort.getBlockZ();
        Rasterplan.Feld feld = plan.feldBei(x, z);

        if (feld != Rasterplan.Feld.PARZELLE) {
            // Erst nachsehen, ob hier eine Gruppe liegt: Nach einem Zusammenlegen ist
            // diese Stelle Bauland, auch wenn der Rasterplan weiter "Weg" sagt. Ohne
            // diesen Zweig hiesse es hier "gehoert allen", waehrend die Schutzwache
            // nebenan fremde Haende abweist - zwei Antworten auf dieselbe Frage.
            Optional<Parzelle> gruppenboden = buch.zustaendigerBesitz(welt, x, z);
            if (gruppenboden.isPresent()) {
                gruppenbodenZeilen(sprache, namen(gruppenboden.get().eigentuemer()))
                        .forEach(spieler::sendMessage);
                return;
            }
            ohneParzelleZeilen(sprache, feld == Rasterplan.Feld.WEG)
                    .forEach(spieler::sendMessage);
            return;
        }

        int px = plan.parzelleX(x);
        int pz = plan.parzelleZ(z);
        // Der Kopf geht VOR dem Blick in die Ablage hinaus, genau wie bisher: Was der
        // Spieler zuerst liest, haengt nicht davon ab, wie lange eine Abfrage braucht.
        infoKopfZeilen(sprache, px, pz).forEach(spieler::sendMessage);

        Optional<Parzelle> gefunden = buch.parzelleAn(welt, x, z);
        if (gefunden.isEmpty()) {
            if (!buch.grenze().enthaeltParzelle(px, pz)) {
                ausserhalbZeilen(sprache).forEach(spieler::sendMessage);
                return;
            }
            if (buch.reserviert(welt, x, z)) {
                ankunftshausZeilen(sprache).forEach(spieler::sendMessage);
                return;
            }
            long preis = preise().preisFuerNaechste(anzahl(spieler));
            boolean amLimit = anzahl(spieler) >= hoechstzahl(spieler);
            freiZeilen(sprache, preis, amLimit, hoechstzahl(spieler),
                    wirtschaft.werte().rangWerbung()).forEach(spieler::sendMessage);
            return;
        }

        Parzelle parzelle = gefunden.get();
        boolean meine = parzelle.gehoert(spieler.getUniqueId());
        vergebenZeilen(sprache, namen(parzelle.eigentuemer()), parzelle.preis(),
                parzelle.mitbauer().isEmpty() ? null : namenListe(parzelle.mitbauer()),
                parzelle.hatElternteil(),
                parzelle.hatElternteil() ? buch.gruppenFelder(welt, x, z).size() : 0,
                meine).forEach(spieler::sendMessage);
    }

    /** Dass hier eine Gruppe liegt, wo der Rasterplan noch "Weg" sagt - und wem sie gehoert. */
    static List<Component> gruppenbodenZeilen(Sprache sprache, String eigentuemer) {
        List<Component> zeilen = new ArrayList<>(
                sprache.bau(ParzellenSatz.INFO_GRUPPENBODEN, 1L, Einsatz.keine()));
        // Dieselbe Zeile wie bei einer vergebenen Parzelle, also derselbe Schluessel:
        // Wer sie umschreibt, soll das nicht an zwei Stellen tun muessen.
        zeilen.addAll(sprache.bau(ParzellenSatz.INFO_EIGENTUEMER, 1L,
                Einsatz.von("name", eigentuemer)));
        return List.copyOf(zeilen);
    }

    /** Die eine Zeile fuer eine Stelle ohne Parzelle: Weg oder Mauer. */
    static List<Component> ohneParzelleZeilen(Sprache sprache, boolean aufDemWeg) {
        // Der Ternaer steht jetzt ueber dem SCHLUESSEL und nicht mehr ueber dem Wortlaut:
        // Zwei Saetze bleiben zwei Saetze, nur stehen sie in der Datei.
        return sprache.bau(aufDemWeg ? ParzellenSatz.INFO_WEG : ParzellenSatz.INFO_MAUER,
                1L, Einsatz.keine());
    }

    /** Der Kopf von {@code /parzelle info}: die Nummer. */
    static List<Component> infoKopfZeilen(Sprache sprache, int px, int pz) {
        return sprache.bau(ParzellenSatz.INFO_KOPF, 1L, nummer(px, pz));
    }

    /**
     * Eine Parzellennummer als zwei Werte - NACKT und ohne Tausenderpunkt.
     *
     * <p>{@code Einsatz.mit(name, long)} schickt eine Zahl durch die deutsche Zahlform,
     * und das ist fuer Geld richtig und fuer eine Nummer falsch: Die Parzelle 1000/0 hiess
     * heute "1000/0" und wuerde damit "1.000/0". Gemessen gilt dasselbe fuer jede andere
     * gezaehlte Zahl dieser Zweige - nur Geldbetraege tragen den Punkt.
     */
    private static Einsatz nummer(int px, int pz) {
        return Einsatz.von("x", String.valueOf(px)).mit("z", String.valueOf(pz));
    }

    /** Eine Parzelle, die es gibt, aber nicht zu haben ist. */
    static List<Component> ausserhalbZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.INFO_AUSSERHALB, 1L, Einsatz.keine());
    }

    /**
     * Eine freie Parzelle: der Preis - und am Limit die Absage samt Werbung.
     *
     * <p>Der Preis bleibt stehen, die Einladung nicht. Wer vier von vier Parzellen hat,
     * soll ruhig sehen, was die fuenfte kosten WUERDE - aber "/parzelle nehmen" darunter
     * ist eine Aufforderung, die an derselben Stelle mit einer Absage endet. Genau das ist
     * der Unterschied zwischen Werbung und Irrefuehrung.
     */
    static List<Component> freiZeilen(Sprache sprache, long preis, boolean amLimit,
                                      int hoechstzahl, String rangWerbung) {
        // Zwei Schluessel und nicht einer mit Wache: Am Limit faellt nicht nur die
        // Einladung weg, auch das Gruen des Preises. Beides steht jetzt im Satz.
        List<Component> zeilen = new ArrayList<>(sprache.bau(
                amLimit ? ParzellenSatz.INFO_FREI_AM_LIMIT : ParzellenSatz.INFO_FREI, 1L,
                Einsatz.von("preis", preisWort(sprache, preis))));
        if (amLimit) {
            zeilen.addAll(sprache.bau(ParzellenSatz.INFO_AM_LIMIT, hoechstzahl,
                    Einsatz.von("anzahl", String.valueOf(hoechstzahl))));
            zeilen.addAll(werbungZeilen(sprache, rangWerbung));
        }
        return List.copyOf(zeilen);
    }

    /**
     * Der Preis als Wort: das Wort fuer die Null, oder ein Betrag.
     *
     * <p>Ein {@code Art.WORT} fuer die Null und kein zweiter Satz je Stelle: Drei Zeilen
     * nennen den Preis, und der Betreiber soll "gratis" einmal aendern koennen.
     */
    private static String preisWort(Sprache sprache, long preis) {
        return preis == 0L
                ? sprache.wort(ParzellenSatz.GRATIS, Einsatz.keine())
                : sprache.betrag(preis);
    }

    /**
     * Eine vergebene Parzelle: Eigentuemer, Preis, Mitbauer, Gruppe - und die Befehle,
     * die dem Eigentuemer offenstehen.
     *
     * @param mitbauer       die Namen, oder {@code null}, wenn keiner eingetragen ist
     * @param gruppenfelder  wie viele Felder die Gruppe hat; ohne Gruppe bedeutungslos
     */
    static List<Component> vergebenZeilen(Sprache sprache, String eigentuemer,
                                          long gekauftFuer, String mitbauer,
                                          boolean teilEinerGruppe, int gruppenfelder,
                                          boolean meine) {
        List<Component> zeilen = new ArrayList<>(sprache.bau(
                ParzellenSatz.INFO_EIGENTUEMER, 1L, Einsatz.von("name", eigentuemer)));
        zeilen.addAll(sprache.bau(ParzellenSatz.INFO_GEKAUFT_FUER, 1L,
                Einsatz.von("preis", gekauftFuer == 0L
                        ? sprache.wort(ParzellenSatz.GRATIS_DIE_ERSTE, Einsatz.keine())
                        : sprache.betrag(gekauftFuer))));
        if (mitbauer != null) {
            zeilen.addAll(sprache.bau(ParzellenSatz.INFO_MITBAUER, 1L,
                    Einsatz.von("namen", mitbauer)));
        }
        if (teilEinerGruppe) {
            // Art.SATZ und nicht Art.GEZAEHLT: Dieser Satz sagt heute auch bei einem Feld
            // "Feldern". Eine Einzahlform waere eine inhaltliche Verbesserung und gehoert
            // nicht nebenbei in einen Umzug, der das Bild gleich halten soll.
            zeilen.addAll(sprache.bau(ParzellenSatz.INFO_GRUPPE, 1L,
                    Einsatz.von("anzahl", String.valueOf(gruppenfelder))));
            if (meine) {
                zeilen.addAll(sprache.bau(ParzellenSatz.INFO_AUFTRENNEN_HINWEIS, 1L,
                        Einsatz.keine()));
            }
        } else if (meine) {
            zeilen.addAll(sprache.bau(ParzellenSatz.INFO_ZUSAMMENLEGEN_HINWEIS, 1L,
                    Einsatz.keine()));
        }
        return List.copyOf(zeilen);
    }

    void nehmen(Player spieler) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        nimmBei(spieler, hier.get().getBlockX(), hier.get().getBlockZ());
    }

    /** Nimmt die Parzelle an dieser Weltkoordinate und sagt das Ergebnis; leer ohne Kauf. */
    private Optional<Parzelle> nimmBei(Player spieler, int blockX, int blockZ) {
        int hoechstzahl = hoechstzahl(spieler);
        var entscheid = buch.nehmen(welt, spieler.getUniqueId(), blockX, blockZ, hoechstzahl);

        switch (entscheid.bescheid()) {
            case ERTEILT -> {
                Parzelle neu = entscheid.parzelle().orElseThrow();
                // Der Blick in die Kasse nur, wo ein Rest genannt wird: Bei der ersten,
                // gratis vergebenen Parzelle fragte auch bisher niemand danach.
                nehmenErteiltZeilen(sprache, neu.x(), neu.z(), entscheid.kosten(),
                        entscheid.kosten() == 0L
                                ? 0L : buch.kasse().guthaben(spieler.getUniqueId()))
                        .forEach(spieler::sendMessage);
            }
            case KEINE_PARZELLE -> (buch.reserviert(welt, blockX, blockZ)
                    ? ankunftshausZeilen(sprache) : nehmenKeinBaulandZeilen(sprache))
                    .forEach(spieler::sendMessage);
            case SCHON_VERGEBEN -> nehmenSchonVergebenZeilen(sprache,
                    namen(entscheid.parzelle().orElseThrow().eigentuemer()))
                    .forEach(spieler::sendMessage);
            case GRENZE_ERREICHT -> nehmenGrenzeZeilen(sprache, hoechstzahl,
                    wirtschaft.werte().rangWerbung()).forEach(spieler::sendMessage);
            case ZU_WENIG_MARK -> nehmenZuWenigZeilen(sprache, entscheid.kosten(),
                    buch.kasse().guthaben(spieler.getUniqueId()))
                    .forEach(spieler::sendMessage);
            case AUSSERHALB -> nehmenAusserhalbZeilen(sprache, buch.grenze().vonX(),
                    buch.grenze().vonZ(), buch.grenze().bisX(), buch.grenze().bisZ())
                    .forEach(spieler::sendMessage);
            default -> nehmenSonstZeilen(sprache, entscheid.bescheid())
                    .forEach(spieler::sendMessage);
        }
        return entscheid.bescheid() == Besitzbuch.Bescheid.ERTEILT
                ? entscheid.parzelle() : Optional.empty();
    }

    /** Heimreise und zufaellige Parzelle [R61b] - {@code null}, solange die Reise fehlt. */
    private volatile Grundwahl wahl;

    /** Die Grundwahl hereingeben - einmal beim Start, wenn es die Reise gibt. */
    void gibWahl(Grundwahl neu) {
        this.wahl = neu;
    }

    private void mitWahl(Player spieler, Consumer<Grundwahl> tat) {
        Grundwahl da = wahl;
        if (da == null) {
            sprache.sende(spieler, AnkunftsSatz.GESTOERT, Einsatz.keine());
            return;
        }
        tat.accept(da);
    }

    /** Die Parzellen fuer {@link Grundwahl} und das Menue im Ankunftshaus. */
    Grundwahl.Grund grund() {
        return parzellengrund;
    }

    private final Grundwahl.Grund parzellengrund = new Grundwahl.Grund() {
        @Override
        public AnkunftsSatz wort() {
            return AnkunftsSatz.WORT_PARZELLE;
        }

        @Override
        public String befehl() {
            return "parzelle";
        }

        @Override
        public boolean da() {
            return rasterSperre == null && wahl != null;
        }

        @Override
        public List<Parzelle> meine(UUID wer) {
            return buch.parzellenVon(welt, wer);
        }

        @Override
        public int anzahl(UUID wer) {
            return buch.anzahlVon(welt, wer);
        }

        @Override
        public long preis(UUID wer) {
            return buch.preisDerNaechsten(welt, wer);
        }

        @Override
        public int hoechstens(Player wer) {
            return hoechstzahl(wer);
        }

        /** {@code /parzelle nehmen} fragt kein Recht. */
        @Override
        public boolean darfNehmen(Player wer) {
            return true;
        }

        @Override
        public List<int[]> freie(int anzahl) {
            return buch.freieNahe(welt, anzahl);
        }

        @Override
        public Optional<Parzelle> nimm(Player wer, int feldX, int feldZ) {
            return nimmBei(wer, buch.plan().mitteX(feldX), buch.plan().mitteZ(feldZ));
        }

        @Override
        public void sagGenug(Player wer) {
            nehmenGrenzeZeilen(sprache, hoechstzahl(wer), wirtschaft.werte().rangWerbung())
                    .forEach(wer::sendMessage);
        }

        @Override
        public Location mitte(int feldX, int feldZ) {
            return new Location(markstadt, buch.plan().mitteX(feldX) + 0.5,
                    Stadtboden.BODEN + 1, buch.plan().mitteZ(feldZ) + 0.5);
        }

        /** Steht in der Mitte ein Haus, dann der Weg an der Suedseite statt auf dem Dach. */
        @Override
        public List<int[]> ausweichen(int feldX, int feldZ) {
            Rasterplan plan = buch.plan();
            return List.of(new int[] {plan.mitteX(feldX),
                    plan.ursprungZ(feldZ) + plan.parzellenTiefe() + 1});
        }

        @Override
        public boolean steht(Player wer) {
            return ortInMarkstadt(wer).isPresent();
        }
    };

    /**
     * Die Parzelle gehoert jetzt ihm - die Nummer und die Rechnung.
     *
     * <p><b>Bei {@code kosten == 0} ist {@code guthaben} bedeutungslos, und der Sendeort
     * gibt dort eine 0 herein, die es in der Kasse nie gab.</b> Dass diese erfundene Zahl
     * nicht in den Satz kommt, haengt allein an der Wache hier - der Sendeort hat
     * dieselbe Bedingung, aber sie entscheidet dort nur, ob die Kasse ueberhaupt gefragt
     * wird. Darum ruft {@code SendewegTest} den Gratisfall auch mit einem HOHEN Guthaben
     * auf: Faellt die Wache, liest der Spieler "Bezahlt: 0 Mark - Rest: 0 Mark", obwohl
     * er 99.000 hat, und nur jene Zeile ist dann rot.
     *
     * @param guthaben der Rest nach dem Kauf; bei {@code kosten == 0} bedeutungslos
     */
    static List<Component> nehmenErteiltZeilen(Sprache sprache, int px, int pz,
                                               long kosten, long guthaben) {
        List<Component> zeilen = new ArrayList<>(
                sprache.bau(ParzellenSatz.NEHMEN_ERTEILT, 1L, nummer(px, pz)));
        zeilen.addAll(kosten == 0L
                ? sprache.bau(ParzellenSatz.NEHMEN_ERSTE_GRATIS, 1L, Einsatz.keine())
                : sprache.bau(ParzellenSatz.BEZAHLT, 1L,
                        rechnung(sprache, kosten, guthaben)));
        return List.copyOf(zeilen);
    }

    /**
     * Bezahlt und Rest - die zwei Werte der Rechnung.
     *
     * <p>Eigene Methode, weil {@code parzelle.bezahlt} denselben Satz auch nach dem
     * Zusammenlegen tragen soll. Beide Betraege gehen durch {@link Sprache#betrag}, also
     * durch {@code waehrung.betrag} - so wie jeder Betrag dieser Datei.
     */
    private static Einsatz rechnung(Sprache sprache, long kosten, long guthaben) {
        return Einsatz.von("betrag", sprache.betrag(kosten))
                .mit("rest", sprache.betrag(guthaben));
    }

    /** Er steht gar nicht auf Bauland. */
    static List<Component> nehmenKeinBaulandZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.NEHMEN_KEIN_BAULAND, 1L, Einsatz.keine());
    }

    /** Die Parzelle des Ankunftshauses - fuer {@code info} und {@code nehmen} [R61a]. */
    static List<Component> ankunftshausZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.NEHMEN_ANKUNFTSHAUS, 1L, Einsatz.keine());
    }

    /** Die Parzelle hat schon einen Eigentuemer. */
    static List<Component> nehmenSchonVergebenZeilen(Sprache sprache, String eigentuemer) {
        return sprache.bau(ParzellenSatz.NEHMEN_SCHON_VERGEBEN, 1L,
                Einsatz.von("name", eigentuemer));
    }

    /** Sein Rang gibt nicht mehr her - mit Zahl und mit Werbung. */
    static List<Component> nehmenGrenzeZeilen(Sprache sprache, int hoechstzahl,
                                              String rangWerbung) {
        List<Component> zeilen = new ArrayList<>(sprache.bau(
                ParzellenSatz.NEHMEN_GRENZE, hoechstzahl,
                Einsatz.von("anzahl", String.valueOf(hoechstzahl))));
        zeilen.addAll(werbungZeilen(sprache, rangWerbung));
        return List.copyOf(zeilen);
    }

    /** Das Geld reicht nicht - was sie kostet und was er hat. */
    static List<Component> nehmenZuWenigZeilen(Sprache sprache, long kosten, long guthaben) {
        // Eine Zeile und keine drei Stuecke: Wer lieber erst das Guthaben nennt, stellt
        // den Satz in der Datei um, und das Gold wandert mit dem Betrag.
        return sprache.bau(ParzellenSatz.NEHMEN_ZU_WENIG, 1L,
                Einsatz.von("betrag", sprache.betrag(kosten))
                        .mit("guthaben", sprache.betrag(guthaben)));
    }

    /** Hinter der Stadtgrenze - mit den Nummern, die es gibt. */
    static List<Component> nehmenAusserhalbZeilen(Sprache sprache, int vonX, int vonZ,
                                                  int bisX, int bisZ) {
        return sprache.bau(ParzellenSatz.NEHMEN_AUSSERHALB, 1L,
                Einsatz.von("von", String.valueOf(vonX))
                        .mit("bis", String.valueOf(bisX))
                        .mit("vonz", String.valueOf(vonZ))
                        .mit("bisz", String.valueOf(bisZ)));
    }

    /** Der Rest, den dieser Zweig nicht eigens benennt. */
    static List<Component> nehmenSonstZeilen(Sprache sprache,
                                             Besitzbuch.Bescheid bescheid) {
        return sprache.bau(ParzellenSatz.NEHMEN_SONST, 1L,
                Einsatz.von("bescheid", bescheid.name()));
    }

    void zeigeListe(Player spieler) {
        List<Parzelle> meine = buch.parzellenVon(welt, spieler.getUniqueId());
        int hoechstzahl = hoechstzahl(spieler);
        listeZeilen(sprache, meine, hoechstzahl,
                preise().preisFuerNaechste(meine.size())).forEach(spieler::sendMessage);
    }

    /**
     * Die eigenen Parzellen - oder die Einladung, die erste zu nehmen.
     *
     * <p>{@code Parzelle} ist ein Satz aus dem Kern, kein Serverobjekt: Deshalb darf die
     * Liste hier herein, und deshalb kann eine Probe diese Zeilen ohne Welt bauen.
     *
     * @param naechsterPreis was die naechste kosten wuerde; nur unter der Hoechstzahl genannt
     */
    static List<Component> listeZeilen(Sprache sprache, List<Parzelle> meine,
                                       int hoechstzahl, long naechsterPreis) {
        if (meine.isEmpty()) {
            return sprache.bau(ParzellenSatz.LISTE_LEER, 1L, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>(sprache.bau(ParzellenSatz.LISTE_KOPF, 1L,
                Einsatz.von("anzahl", String.valueOf(meine.size()))
                        .mit("hoechstzahl", String.valueOf(hoechstzahl))));
        for (Parzelle parzelle : meine) {
            // Die zwei Anhaenge sind ENTWEDER ihr Wortstueck ODER leer. Ein leerer Wert
            // verschwindet rueckstandslos, weil ein eingesetzter Wert ein Blatt ist -
            // darum braucht die Zeile keine vier Fassungen fuer vier Kombinationen.
            zeilen.addAll(sprache.bau(ParzellenSatz.LISTE_ZEILE, 1L,
                    nummer(parzelle.x(), parzelle.z())
                            .mit("preis", preisWort(sprache, parzelle.preis()))
                            .mit("mitbauer", parzelle.mitbauer().isEmpty() ? ""
                                    : sprache.wort(ParzellenSatz.LISTE_MITBAUER,
                                            Einsatz.von("anzahl", String.valueOf(
                                                    parzelle.mitbauer().size()))))
                            // Sonst saehe eine Gruppe aus zwei Feldern in der Liste
                            // genauso aus wie zwei einzelne Parzellen - und der Spieler
                            // wuesste nicht, warum /parzelle aufgeben bei ihnen nicht geht.
                            .mit("gruppe", parzelle.hatElternteil()
                                    ? sprache.wort(ParzellenSatz.LISTE_GRUPPE,
                                            Einsatz.keine())
                                    : "")));
        }
        if (meine.size() < hoechstzahl) {
            zeilen.addAll(sprache.bau(ParzellenSatz.LISTE_NAECHSTE, 1L,
                    Einsatz.von("betrag", sprache.betrag(naechsterPreis))));
        }
        return List.copyOf(zeilen);
    }

    void zeigeMitbauer(Player spieler) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        Optional<Parzelle> gefunden = buch.zustaendigerBesitz(welt, ort.getBlockX(),
                ort.getBlockZ());
        if (gefunden.isEmpty()) {
            mitbauerKeineParzelleZeilen(sprache).forEach(spieler::sendMessage);
            return;
        }
        Parzelle parzelle = gefunden.get();
        mitbauerZeilen(sprache, parzelle.x(), parzelle.z(),
                parzelle.mitbauer().isEmpty() ? null : namenListe(parzelle.mitbauer()),
                parzelle.gehoert(spieler.getUniqueId())).forEach(spieler::sendMessage);
    }

    /** Hier gibt es keine Parzelle, zu der eine Mitbauerliste gehoeren wuerde. */
    static List<Component> mitbauerKeineParzelleZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.MITBAUER_KEINE_PARZELLE, 1L, Einsatz.keine());
    }

    /**
     * Die Mitbauerliste - und fuer den Eigentuemer die Befehle dazu.
     *
     * @param mitbauer die Namen, oder {@code null}, wenn niemand eingetragen ist
     */
    static List<Component> mitbauerZeilen(Sprache sprache, int px, int pz, String mitbauer,
                                          boolean meine) {
        // Das Wort fuer die leere Liste ist ein WERT und kommt darum aus der Datei:
        // Es wird in mitbauer.kopf eingesetzt, wo der Betreiber es sonst nicht
        // erreichen koennte.
        String namen = mitbauer == null
                ? sprache.wort(ParzellenSatz.MITBAUER_NIEMAND, Einsatz.keine())
                : mitbauer;
        List<Component> zeilen = new ArrayList<>(sprache.bau(ParzellenSatz.MITBAUER_KOPF,
                1L, nummer(px, pz).mit("namen", namen)));
        if (meine) {
            zeilen.addAll(sprache.bau(ParzellenSatz.MITBAUER_BEFEHLE, 1L,
                    Einsatz.keine()));
        }
        return List.copyOf(zeilen);
    }

    void mitbauerHinzu(Player spieler, Location ort, String name) {
        Optional<UUID> betroffener = findeSpieler(name);
        if (betroffener.isEmpty()) {
            unbekannterSpielerZeilen(sprache).forEach(spieler::sendMessage);
            return;
        }
        var entscheid = buch.mitbauerHinzufuegen(welt, spieler.getUniqueId(),
                ort.getBlockX(), ort.getBlockZ(), betroffener.get());
        switch (entscheid.bescheid()) {
            case ERTEILT -> mitbauerErteiltZeilen(sprache, name)
                    .forEach(spieler::sendMessage);
            case SCHON_EINGETRAGEN -> mitbauerSchonDrinZeilen(sprache, name)
                    .forEach(spieler::sendMessage);
            default -> absage(spieler, entscheid.bescheid());
        }
    }

    /** Diesen Namen kennt der Server nicht. */
    static List<Component> unbekannterSpielerZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.MITBAUER_UNBEKANNT, 1L, Einsatz.keine());
    }

    /** Eingetragen. */
    static List<Component> mitbauerErteiltZeilen(Sprache sprache, String name) {
        return sprache.bau(ParzellenSatz.MITBAUER_HINZU_ERTEILT, 1L,
                Einsatz.von("name", name));
    }

    /** Stand schon auf der Liste. */
    static List<Component> mitbauerSchonDrinZeilen(Sprache sprache, String name) {
        return sprache.bau(ParzellenSatz.MITBAUER_SCHON_DRIN, 1L,
                Einsatz.von("name", name));
    }

    /**
     * Traegt einen Mitbauer aus - und sucht ihn zuerst auf der Parzelle selbst.
     *
     * <p>Das ist der Unterschied zum Eintragen: Dort muss ein Spieler erst gefunden werden,
     * hier steht er schon auf einer Liste. Vorher ging auch das Austragen ueber die
     * Spielerhistorie, und damit war genau der Eintrag unentfernbar, den die Anzeige als
     * UUID-Anfang zeigt - weil es zu ihm keinen Namen mehr gibt, den jemand nachschlagen
     * koennte. Gesucht wird gegen dieselbe Zeichenfolge, die die Anzeige ausgibt.
     */
    void mitbauerWeg(Player spieler, Location ort, String name) {
        Optional<Parzelle> gefunden = buch.zustaendigerBesitz(welt, ort.getBlockX(),
                ort.getBlockZ());
        Optional<UUID> betroffener = gefunden
                .flatMap(parzelle -> ausDerListe(parzelle, name))
                .or(() -> findeSpieler(name));
        if (betroffener.isEmpty()) {
            niemandMitDemNamenZeilen(sprache).forEach(spieler::sendMessage);
            return;
        }
        var entscheid = buch.mitbauerEntfernen(welt, spieler.getUniqueId(),
                ort.getBlockX(), ort.getBlockZ(), betroffener.get());
        switch (entscheid.bescheid()) {
            case ERTEILT -> mitbauerWegErteiltZeilen(sprache, name)
                    .forEach(spieler::sendMessage);
            case NICHT_EINGETRAGEN -> mitbauerNichtDrinZeilen(sprache, name)
                    .forEach(spieler::sendMessage);
            default -> absage(spieler, entscheid.bescheid());
        }
    }

    /** Auf dieser Parzelle steht niemand mit diesem Namen. */
    static List<Component> niemandMitDemNamenZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.MITBAUER_NIEMAND_MIT_DEM_NAMEN, 1L,
                Einsatz.keine());
    }

    /** Ausgetragen. */
    static List<Component> mitbauerWegErteiltZeilen(Sprache sprache, String name) {
        return sprache.bau(ParzellenSatz.MITBAUER_WEG_ERTEILT, 1L,
                Einsatz.von("name", name));
    }

    /** Stand gar nicht auf der Liste. */
    static List<Component> mitbauerNichtDrinZeilen(Sprache sprache, String name) {
        return sprache.bau(ParzellenSatz.MITBAUER_NICHT_DRIN, 1L,
                Einsatz.von("name", name));
    }

    /** Einen Eintrag der Mitbauerliste an der Zeichenfolge erkennen, die angezeigt wird. */
    private static Optional<UUID> ausDerListe(Parzelle parzelle, String eingabe) {
        for (UUID kandidat : parzelle.mitbauer()) {
            if (namen(kandidat).equalsIgnoreCase(eingabe)
                    || kandidat.toString().equalsIgnoreCase(eingabe)) {
                return Optional.of(kandidat);
            }
        }
        return Optional.empty();
    }

    void warneVorAufgeben(Player spieler) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        Optional<Parzelle> gefunden = buch.zustaendigerBesitz(welt, ort.getBlockX(),
                ort.getBlockZ());
        if (gefunden.isEmpty() || !gefunden.get().gehoert(spieler.getUniqueId())) {
            nichtDeineParzelleZeilen(sprache).forEach(spieler::sendMessage);
            return;
        }
        Parzelle parzelle = gefunden.get();
        if (parzelle.hatElternteil()) {
            // Aufgeben verweigert auf einem Gruppenkind. Das sagt sich hier besser als
            // erst nach der Bestaetigung, mit dem allgemeinen Satz aus absage().
            aufgebenGruppeZeilen(sprache).forEach(spieler::sendMessage);
            return;
        }
        aufgebenWarnungZeilen(sprache, parzelle.x(), parzelle.z())
                .forEach(spieler::sendMessage);
    }

    /** Hier steht er nicht auf eigenem Boden. */
    static List<Component> nichtDeineParzelleZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.AUFGEBEN_NICHT_DEINE, 1L, Einsatz.keine());
    }

    /** Ein Gruppenkind laesst sich nicht einzeln aufgeben. */
    static List<Component> aufgebenGruppeZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.AUFGEBEN_GRUPPE, 1L, Einsatz.keine());
    }

    /**
     * Die Warnung vor dem Aufgeben - EIN Satz, der drei Chatzeilen ergibt.
     *
     * <p>Drei Sendestellen wurden eine Zeile der Datei mit zwei Umbruchmarken. Jede der
     * drei traegt ihre eigene Farbe, und genau das ist der Grund: Drei Schluessel koennte
     * der Betreiber faerben, aber nicht umstellen.
     */
    static List<Component> aufgebenWarnungZeilen(Sprache sprache, int px, int pz) {
        return sprache.bau(ParzellenSatz.AUFGEBEN_WARNUNG, 1L, nummer(px, pz));
    }

    /**
     * Gibt die Parzelle auf, die im Befehl steht - nicht die, auf der der Spieler steht.
     *
     * <p>Der Unterschied ist der ganze Punkt: Vorher las dieser Zweig den Ort neu ein, und
     * ein Schritt ueber den Weg zwischen Warnung und Bestaetigung gab die Nachbarparzelle
     * auf. Jetzt muss der Spieler immer noch auf der Parzelle stehen, die er aufgibt, aber
     * es muss auch dieselbe sein, die im Befehl steht.
     */
    void aufgeben(Player spieler, int gemeintX, int gemeintZ) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        if (!stehtAuf(spieler, ort, gemeintX, gemeintZ,
                ParzellenSatz.TAT_NICHTS_AUFGEGEBEN)) {
            return;
        }
        Besitzbuch.Entscheid entscheid;
        try {
            entscheid = buch.aufgeben(welt, spieler.getUniqueId(),
                    ort.getBlockX(), ort.getBlockZ());
        } catch (RuntimeException fehler) {
            // Hielten Kistenshops die Parzelle [B43 Nacharbeit], NENNT der Satz sie; jede
            // andere Stoerung geht ihren bisherigen Weg.
            String orte = Ladenshops.orte(buch.stehendeShops(welt, ort.getBlockX(),
                    ort.getBlockZ()));
            if (orte.isEmpty()) {
                throw fehler;
            }
            protokoll.log(Level.WARNING, "Parzelle " + gemeintX + "/" + gemeintZ
                    + ": Aufgeben gescheitert, Kistenshops stehen bei " + orte + " ("
                    + fehler.getClass().getSimpleName() + ").");
            sprache.bau(ParzellenSatz.AUFGEBEN_SHOPS_STEHEN, 1L,
                    nummer(gemeintX, gemeintZ).mit("orte", orte))
                    .forEach(spieler::sendMessage);
            return;
        }
        if (entscheid.erteilt()) {
            Parzelle weg = entscheid.parzelle().orElseThrow();
            aufgegebenZeilen(sprache, weg.x(), weg.z()).forEach(spieler::sendMessage);
            return;
        }
        absage(spieler, entscheid.bescheid());
    }

    /** Die Parzelle ist wieder frei. */
    static List<Component> aufgegebenZeilen(Sprache sprache, int px, int pz) {
        return sprache.bau(ParzellenSatz.AUFGEBEN_ERTEILT, 1L, nummer(px, pz));
    }

    // --- Zusammenlegen und Auftrennen ------------------------------------------

    /**
     * Der Zweig {@code /parzelle zusammenlegen <richtung>} - vier Literale, kein Textfeld.
     *
     * <p>Brigadier vergleicht die Literale selbst und schlaegt sie vor. Ein Textfeld
     * muesste den Namen zurueck in eine {@link Richtung} uebersetzen, und dabei liegt die
     * Falle mit dem Gebietsschema: {@code toUpperCase()} macht aus "sued" auf einem
     * tuerkischen Rechner "SUED" mit Punkt auf dem I, und der Befehl scheitert auf genau
     * einem Rechner der Welt. Diese Falle wird hier gar nicht gebaut.
     */
    private LiteralArgumentBuilder<CommandSourceStack> zusammenlegenZweig() {
        LiteralArgumentBuilder<CommandSourceStack> zweig = Commands.literal("zusammenlegen");
        for (Richtung richtung : Richtung.values()) {
            zweig.then(Commands.literal(richtung.wort())
                    .executes(fuerSpieler(spieler -> warneVorZusammenlegen(spieler, richtung)))
                    // Die Nummer gehoert in die Bestaetigung, genau wie beim Aufgeben: Ohne
                    // sie legt ein Schritt ueber den Weg zwischen Warnung und Bestaetigung
                    // ein anderes Paar zusammen - zu einem anderen Preis, und bezahlt ist
                    // es dann.
                    .then(Commands.literal("bestaetigen")
                            .then(Commands.argument("x", IntegerArgumentType.integer())
                                    .then(Commands.argument("z",
                                                    IntegerArgumentType.integer())
                                            .executes(z -> mitNummer(z,
                                                    (spieler, gemeintX, gemeintZ)
                                                            -> zusammenlegen(spieler,
                                                            richtung, gemeintX,
                                                            gemeintZ)))))));
        }
        return zweig;
    }

    /**
     * Was ein Zusammenlegen kosten wuerde - und was es mit dem Weg macht.
     *
     * <p>Gerechnet wird mit {@link Besitzbuch#pruefeZusammenlegen}, also mit derselben
     * Formel, die anschliessend abbucht. Eine eigene Rechnung hier waere der zweite Weg zur
     * selben Tat, und einer von beiden nennt irgendwann einen anderen Betrag.
     */
    void warneVorZusammenlegen(Player spieler, Richtung richtung) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        int felder = gruppenFelder(spieler);
        var entscheid = buch.pruefeZusammenlegen(welt, spieler.getUniqueId(),
                ort.getBlockX(), ort.getBlockZ(), richtung, felder);
        if (entscheid.bescheid() == Besitzbuch.Bescheid.GRUPPE_ZU_GROSS) {
            gruppeZuGrossZeilen(sprache, felder, wirtschaft.werte().rangWerbung())
                    .forEach(spieler::sendMessage);
            return;
        }
        if (!entscheid.erteilt()) {
            absage(spieler, entscheid.bescheid());
            return;
        }

        Rasterplan plan = buch.plan();
        int px = plan.parzelleX(ort.getBlockX());
        int pz = plan.parzelleZ(ort.getBlockZ());
        long guthaben = buch.kasse().guthaben(spieler.getUniqueId());

        zusammenlegenWarnungZeilen(sprache, px, pz, richtung, entscheid.kosten(), guthaben)
                .forEach(spieler::sendMessage);
    }

    /**
     * Die Gruppe waere zu gross - mit Zahl und mit Werbung.
     *
     * <p>Mit Zahl und nicht mit dem allgemeinen Satz: "dein Rang erlaubt nicht mehr"
     * laesst offen, was er erlaubt.
     *
     * <p><b>Es ist derselbe Bescheid und darum derselbe Weg.</b> Gemessen sendet dieser
     * Zweig woertlich das, was {@code absageZeilen} fuer {@code GRUPPE_ZU_GROSS} sendet -
     * bis zum zweiten Zug baute er die Worte nur selbst, und darum trug der Schluessel in
     * der Vorlage die Marke {@code HALB IN KRAFT:}. Jetzt geht er durch dieselbe Methode:
     * WELCHER Satz zu dem Bescheid gehoert und WELCHE Zahl er nennt, entscheidet allein
     * {@code Sprachschluessel}. Zwei Wege zur selben Tat laufen irgendwann auseinander,
     * und ein zweiter namentlicher Griff auf den Schluessel haette ausserdem
     * {@code GrenzeTest.jederSchluesselWirdGesendet} rot gemacht: Der Bescheid wird ueber
     * eine Familienfunktion gewaehlt und nirgends getippt.
     */
    static List<Component> gruppeZuGrossZeilen(Sprache sprache, int felder,
                                               String rangWerbung) {
        // amLimit false und hoechstzahl 0: Fuer diesen Bescheid sagt
        // Sprachschluessel.zahlquelle GRUPPENFELDER, also nennt der Satz felder. Die 0
        // steht da, damit ein Griff zur falschen Quelle im Spiel als "0 Parzellen"
        // auffaellt und SendewegTest 33m rot wird - und nicht stumm plausibel bleibt.
        return absageZeilen(sprache, Besitzbuch.Bescheid.GRUPPE_ZU_GROSS, false, 0,
                felder, rangWerbung);
    }

    /**
     * Die Warnung vor dem Zusammenlegen: Gebuehr und was mit dem Weg geschieht - und
     * zuletzt entweder die Bestaetigungszeile oder der Hinweis auf das fehlende Geld.
     */
    static List<Component> zusammenlegenWarnungZeilen(Sprache sprache, int px, int pz,
                                                      Richtung richtung, long kosten,
                                                      long guthaben) {
        // Die fuenf Zeilen sind EIN Satz der Datei - von Hand umgebrochen, also mit
        // Umbruchmarken (Bauplan 7). Der Nachbar wird hier gerechnet und als WERT
        // uebergeben: Im Satz steht seine Nummer, nicht die Richtung.
        List<Component> zeilen = new ArrayList<>(sprache.bau(
                ParzellenSatz.ZUSAMMENLEGEN_WARNUNG, 1L, nummer(px, pz)
                        .mit("nachbar-x", String.valueOf(px + richtung.dx()))
                        .mit("nachbar-z", String.valueOf(pz + richtung.dz()))
                        .mit("betrag", sprache.betrag(kosten))
                        .mit("guthaben", sprache.betrag(guthaben))));
        if (guthaben < kosten) {
            // Das Geld prueft pruefeZusammenlegen absichtlich nicht - es ist die einzige
            // Pruefung, die bei Erfolg schreibt. Hier wird nur verglichen.
            zeilen.addAll(sprache.bau(ParzellenSatz.ZUSAMMENLEGEN_ZU_WENIG, 1L,
                    Einsatz.keine()));
            return List.copyOf(zeilen);
        }
        zeilen.addAll(sprache.bau(ParzellenSatz.ZUSAMMENLEGEN_BESTAETIGEN, 1L,
                nummer(px, pz).mit("richtung", richtung.wort())));
        return List.copyOf(zeilen);
    }

    void zusammenlegen(Player spieler, Richtung richtung, int gemeintX, int gemeintZ) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        if (!stehtAuf(spieler, ort, gemeintX, gemeintZ,
                ParzellenSatz.TAT_NICHTS_ZUSAMMENGELEGT)) {
            return;
        }
        // Was VOR dieser Zusammenlegung schon Gruppe war, und zwar auf beiden Seiten. Auf
        // einer alten Fuge steht inzwischen ein Haus; sie noch einmal zu fuellen wuerde das
        // Erdgeschoss auf Gras zuruecksetzen. Die Felder beider Seiten einzeln holen und
        // nicht zusammen: Vereinigt waeren sie genau die neue Gruppe, und dann gaebe es
        // nichts zu fuellen.
        Rasterplan plan = buch.plan();
        int px = plan.parzelleX(ort.getBlockX());
        int pz = plan.parzelleZ(ort.getBlockZ());
        List<List<Parzelle>> schonGelegt = List.of(
                buch.gruppenFelder(welt, ort.getBlockX(), ort.getBlockZ()),
                buch.gruppenFelder(welt, plan.ursprungX(px + richtung.dx()),
                        plan.ursprungZ(pz + richtung.dz())));
        var entscheid = buch.zusammenlegen(welt, spieler.getUniqueId(),
                ort.getBlockX(), ort.getBlockZ(), richtung, gruppenFelder(spieler));
        if (!entscheid.erteilt()) {
            absage(spieler, entscheid.bescheid());
            return;
        }
        List<Parzelle> gruppe = buch.gruppenFelder(welt, ort.getBlockX(), ort.getBlockZ());
        zusammengelegtZeilen(sprache, gruppe.size(), entscheid.kosten(),
                buch.kasse().guthaben(spieler.getUniqueId()))
                .forEach(spieler::sendMessage);
        andereDenBoden(spieler, wegbau.fuellLauf(gruppe, schonGelegt),
                ParzellenSatz.BODEN_WEG_IST_BAULAND, "Fuellen " + px + "/" + pz, gruppe);
    }

    /**
     * Zusammengelegt - die Felderzahl und die Rechnung.
     *
     * <p>Die Rechnung ist {@code parzelle.bezahlt}, derselbe Satz wie nach einem Kauf.
     * Damit ist die Marke {@code HALB IN KRAFT:} auf diesem Schluessel aufgeloest: Bis zu
     * diesem Zug baute diese Methode die Worte selbst, und der Betreiber las im Spiel
     * beides nebeneinander.
     */
    static List<Component> zusammengelegtZeilen(Sprache sprache, int felder, long kosten,
                                                long guthaben) {
        List<Component> zeilen = new ArrayList<>(sprache.bau(
                ParzellenSatz.ZUSAMMENLEGEN_ERTEILT, 1L,
                Einsatz.von("anzahl", String.valueOf(felder))));
        zeilen.addAll(sprache.bau(ParzellenSatz.BEZAHLT, 1L,
                rechnung(sprache, kosten, guthaben)));
        return List.copyOf(zeilen);
    }

    /**
     * Warnt vor dem Auftrennen - und nennt vorher, wie viele Bloecke dabei verschwinden.
     *
     * <p>Das ist der Grund, warum es diese Warnung ueberhaupt gibt. Nach dem Zusammenlegen
     * ist die ehemalige Wegflaeche Bauland, und der Spieler baut dort. Beim Auftrennen muss
     * der Weg zurueck, sonst stuende eine Mauer quer ueber einer oeffentlichen Strasse, die
     * niemand mehr entfernen darf. Also wird geraeumt - aber nicht, ohne es vorher zu sagen.
     */
    void warneVorAuftrennen(Player spieler) {
        warneVorAuftrennen(spieler, false);
    }

    /**
     * Wie {@link #warneVorAuftrennen(Player)}; mit {@code abschaetzen} laeuft die
     * Abschaetzung auch bei einem grossen Grundstueck ({@code /parzelle auftrennen alles
     * abschaetzen}) [F37].
     */
    void warneVorAuftrennen(Player spieler, boolean abschaetzen) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        var entscheid = buch.pruefeAuftrennen(welt, spieler.getUniqueId(),
                ort.getBlockX(), ort.getBlockZ());
        if (!entscheid.erteilt()) {
            absage(spieler, entscheid.bescheid());
            return;
        }
        Parzelle anker = entscheid.parzelle().orElseThrow();
        List<Parzelle> gruppe = buch.gruppenFelder(welt, ort.getBlockX(), ort.getBlockZ());
        Wegbau.Lauf<Wegbau.Aufwand> lauf = wegbau.aufwandLauf(gruppe, List.of());
        List<Component> warnung = auftrennenWarnungZeilen(sprache, gruppe.size());
        if (erstAufWunsch(spieler, lauf, abschaetzen, warnung,
                ParzellenSatz.AUFTRENNEN_ALLES_ABSCHAETZEN)) {
            return;
        }
        if (zuSchnellHintereinander(spieler)) {
            return;
        }

        // Die drei Zeilen zuerst, dann die Abschaetzung: Sie liest jeden Block ueber dem
        // Weg und braucht dafuer Zeit. Wer sie vorzieht, laesst den Spieler vor leerem
        // Chat warten - es ist derselbe Grund, aus dem es die Abklingzeit darueber gibt.
        warnung.forEach(spieler::sendMessage);
        schaetze(spieler, lauf,
                auftrennenBestaetigenZeilen(sprache, anker.x(), anker.z()),
                "Abschaetzung " + anker.x() + "/" + anker.z());
    }

    /**
     * Die Rueckfrage bei einem grossen Grundstueck [F37] - fuer BEIDE Warnungen, an einer
     * Stelle. Ab {@link Bodenlauf#RUECKFRAGE_AB_SPALTEN} Fugenspalten (gezaehlt aus der
     * Geometrie, ohne einen Blockzugriff) kommen die Warnzeilen und der Hinweis auf die
     * Form mit {@code abschaetzen}, aber keine Abschaetzung. Vor der Abklingzeit: Die
     * Rueckfrage liest nichts und soll die Abschaetzung danach nicht warten lassen.
     *
     * @return ob die Rueckfrage gesendet wurde - dann ist der Befehl fertig
     */
    private boolean erstAufWunsch(Player spieler, Wegbau.Lauf<Wegbau.Aufwand> lauf,
                                  boolean abschaetzen, List<Component> warnung,
                                  Satz rueckfrage) {
        if (abschaetzen || !Bodenlauf.mitRueckfrage(lauf.offen())) {
            return false;
        }
        List<Component> zeilen = new ArrayList<>(warnung);
        zeilen.addAll(sprache.bau(rueckfrage, 1L, Einsatz.keine()));
        zeilen.forEach(spieler::sendMessage);
        return true;
    }

    /**
     * Die Abschaetzung in die Schlange [F37] - Aufwand und Bestaetigungszeile kommen, wenn
     * sie fertig ist; bei zwei Feldern also noch im Befehl. Eine neue Abschaetzung desselben
     * Spielers ersetzt seine offene. Ist er inzwischen fort, geht die Zeile ins Leere - ein
     * abgemeldeter Spieler nimmt keine Nachricht mehr an. Bricht sie ab, liest er eine
     * eigene Zeile statt nichts.
     */
    private void schaetze(Player spieler, Wegbau.Lauf<Wegbau.Aufwand> lauf,
                          List<Component> bestaetigen, String was) {
        bodenlauf.stelle(new Bodenlauf.Auftrag(lauf, () -> {
            nenneAufwand(spieler, lauf.ergebnis());
            bestaetigen.forEach(spieler::sendMessage);
        }, fehler -> aufwandFehlerZeilen(sprache).forEach(spieler::sendMessage), false,
                spieler.getUniqueId(), was));
    }

    /** Die Abschaetzung brach ab - an der Welt hat sich nichts geaendert [F37]. */
    static List<Component> aufwandFehlerZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.AUFWAND_FEHLER, 1L, Einsatz.keine());
    }

    /** Ein Tick der Bodenarbeit [F37] - aus dem Takt in {@code FreimarkenPlugin}. */
    void bodenTakt() {
        bodenlauf.takt();
    }

    /** Beim Abschalten: offene Bodenarbeit, die die Welt aendert, zu Ende [F37]. */
    void bodenLeerlaufen() {
        bodenlauf.leerlaufen();
    }

    /**
     * {@code /freimarken boden <x> <z> [ok]} [F37]: zieht den Weg um diese Rasterzelle der
     * Ablage nach - nach einem abgebrochenen Zurueckbau etwa. Ohne ok nur die Vorschau.
     * Die Regel steht in {@link Wegbau#nachzugLauf}, der Text in {@link Bodennachzug}.
     *
     * <p>Die Gruppen kommen aus den neun Zellen um die genannte: Nur eine Gruppe mit einer
     * dieser Zellen kann eine Stelle des Rings beanspruchen.
     */
    void bodenNachziehen(net.kyori.adventure.audience.Audience an, String wer, int zelleX,
                         int zelleZ, boolean tun) {
        Rasterplan plan = buch.plan();
        java.util.Map<Long, List<Parzelle>> gruppen = new java.util.LinkedHashMap<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                List<Parzelle> gruppe = buch.gruppenFelder(welt,
                        plan.ursprungX(zelleX + dx), plan.ursprungZ(zelleZ + dz));
                if (gruppe.size() >= 2) {
                    gruppen.putIfAbsent(gruppe.get(0).elternId(), gruppe);
                }
            }
        }
        Wegbau.Lauf<Wegbau.Nachzug> lauf = wegbau.nachzugLauf(zelleX, zelleZ,
                List.copyOf(gruppen.values()), tun);
        bodenlauf.stelle(new Bodenlauf.Auftrag(lauf, () -> {
            Wegbau.Nachzug ergebnis = lauf.ergebnis();
            if (tun) {
                protokoll.info("Boden um " + zelleX + "/" + zelleZ + " nachgezogen von " + wer
                        + ": " + ergebnis.spalten() + " Spalten, " + ergebnis.geaendert()
                        + " Bloecke.");
            }
            Bodennachzug.sende(an, Bodennachzug.zeilen(sprache, zelleX, zelleZ, tun, ergebnis));
        }, fehler -> Bodennachzug.sende(an,
                Bodennachzug.fehlerZeilen(sprache, zelleX, zelleZ)),
                tun, null, "Nachzug " + zelleX + "/" + zelleZ));
    }

    /**
     * Die Warnung vor dem ganzen Auftrennen - EIN Satz, drei Chatzeilen.
     *
     * <p>Die dritte Zeile traegt zwei doppelte Anfuehrungszeichen mitten im Wert. Weil
     * jeder Wert der Vorlage selbst in doppelten Anfuehrungszeichen steht, tragen sie
     * dort je einen Backslash - der einzige Satz dieses Zuges, der eine YAML-Maskierung
     * braucht.
     */
    static List<Component> auftrennenWarnungZeilen(Sprache sprache, int felder) {
        return sprache.bau(ParzellenSatz.AUFTRENNEN_ALLES_WARNUNG, 1L,
                Einsatz.von("anzahl", String.valueOf(felder)));
    }

    /** Die Bestaetigungszeile fuer das ganze Auftrennen - mit der Nummer des Ankers. */
    static List<Component> auftrennenBestaetigenZeilen(Sprache sprache, int px, int pz) {
        return sprache.bau(ParzellenSatz.AUFTRENNEN_ALLES_BESTAETIGEN, 1L,
                nummer(px, pz));
    }

    /**
     * Warnt vor dem Herausloesen des Feldes, auf dem der Spieler steht.
     *
     * <p>Zurueck kommt nur der Weg zu diesem einen Feld. Die Wege im Rest des
     * Grundstuecks bleiben Bauland - sonst muesste der Spieler sie neu bezahlen, nur weil
     * er ein Feld abgeben wollte.
     */
    void warneVorHerausloesen(Player spieler) {
        warneVorHerausloesen(spieler, false);
    }

    /**
     * Wie {@link #warneVorHerausloesen(Player)}; mit {@code abschaetzen} laeuft die
     * Abschaetzung auch bei grossen Fugen ({@code /parzelle auftrennen abschaetzen}) [F37].
     */
    void warneVorHerausloesen(Player spieler, boolean abschaetzen) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        var entscheid = buch.pruefeHerausloesen(welt, spieler.getUniqueId(),
                ort.getBlockX(), ort.getBlockZ());
        if (!entscheid.erteilt()) {
            absage(spieler, entscheid.bescheid());
            return;
        }
        Parzelle feld = entscheid.parzelle().orElseThrow();
        List<Parzelle> gruppe = buch.gruppenFelder(welt, ort.getBlockX(), ort.getBlockZ());
        List<Parzelle> bleibend = ohneDasFeld(gruppe, feld);
        Wegbau.Lauf<Wegbau.Aufwand> lauf = wegbau.aufwandLauf(gruppe, bleibt(bleibend));
        List<Component> warnung = herausloesenWarnungZeilen(sprache, gruppe.size(), feld.x(),
                feld.z(), bleibend.size());
        if (erstAufWunsch(spieler, lauf, abschaetzen, warnung,
                ParzellenSatz.AUFTRENNEN_FELD_ABSCHAETZEN)) {
            return;
        }
        if (zuSchnellHintereinander(spieler)) {
            return;
        }

        // Dieselbe Reihenfolge wie beim ganzen Auftrennen: erst der Text, dann die
        // Abschaetzung, dann die Bestaetigungszeile.
        warnung.forEach(spieler::sendMessage);
        schaetze(spieler, lauf,
                herausloesenBestaetigenZeilen(sprache, feld.x(), feld.z()),
                "Abschaetzung " + feld.x() + "/" + feld.z());
    }

    /**
     * Die Warnung vor dem Herausloesen - und bei einer Gruppe aus zwei Feldern die vor
     * dem ganzen Auftrennen. Zuletzt in beiden Faellen der Hinweis auf den Weg; alles,
     * was vor der Abschaetzung steht.
     *
     * @param bleibend wie viele Felder danach noch Gruppe waeren
     */
    static List<Component> herausloesenWarnungZeilen(Sprache sprache, int felder,
                                                     int feldX, int feldZ, int bleibend) {
        List<Component> zeilen = new ArrayList<>();
        if (bleibend < 2) {
            zeilen.addAll(sprache.bau(ParzellenSatz.AUFTRENNEN_FELD_WARNUNG_ZWEI, 1L,
                    Einsatz.von("anzahl", String.valueOf(felder))));
        } else {
            zeilen.addAll(sprache.bau(ParzellenSatz.AUFTRENNEN_FELD_WARNUNG, 1L,
                    nummer(feldX, feldZ).mit("anzahl", String.valueOf(bleibend))));
        }
        // Dieselbe Zeile unter BEIDEN Faellen - darum steht ihr Schluessel unter
        // auftrennen und nicht unter auftrennen.feld.
        zeilen.addAll(sprache.bau(ParzellenSatz.AUFTRENNEN_WEG_KOMMT_ZURUECK, 1L,
                Einsatz.keine()));
        return List.copyOf(zeilen);
    }

    /** Die Bestaetigungszeile fuer das Herausloesen - mit der Nummer des Feldes. */
    static List<Component> herausloesenBestaetigenZeilen(Sprache sprache, int px, int pz) {
        return sprache.bau(ParzellenSatz.AUFTRENNEN_FELD_BESTAETIGEN, 1L, nummer(px, pz));
    }

    /**
     * Ob diese Abschaetzung noch warten muss.
     *
     * <p>Gefragt wird erst, wenn feststeht, dass der Befehl ueberhaupt durchgeht: Eine
     * Absage ist billig, und wer falsch steht, soll das sofort erfahren und nicht erst
     * nach drei Sekunden.
     */
    private boolean zuSchnellHintereinander(Player spieler) {
        long rest = abschaetzungen.restNs(spieler.getUniqueId(), System.nanoTime());
        if (rest <= 0L) {
            return false;
        }
        long sekunden = (rest + 999_999_999L) / 1_000_000_000L;
        zuSchnellZeilen(sprache, sekunden).forEach(spieler::sendMessage);
        return true;
    }

    /**
     * Die Abschaetzung muss noch warten - mit der Restzeit.
     *
     * <p>{@code Art.GEZAEHLT}: Der Ternaer ueber dem Wortlaut ist weg, die Wahl zwischen
     * "Sekunde" und "Sekunden" trifft {@code Sprache.bau} an der einen Stelle.
     *
     * <p><b>Bei null oder weniger Sekunden GAR NICHTS</b> - wie {@link #aufwandZeilen} bei
     * zwei Nullen. Die Wache steht hier UND im Zweig darueber, und das ist Absicht: Der
     * Zweig entscheidet, ob der Befehl ueberhaupt wartet, diese Zeile entscheidet, was der
     * Spieler liest. Bewacht war bisher nur die erste; aus {@code rest <= 0} ein
     * {@code rest < 0} zu machen hielt jede Probe gruen, und der Spieler las "Noch 0
     * Sekunden" und wartete auf etwas, das nicht kommt. Jetzt faengt {@code SendewegTest}
     * die zweite Haelfte, und die eine Stelle traegt Wache UND Probe.
     */
    static List<Component> zuSchnellZeilen(Sprache sprache, long sekunden) {
        if (sekunden <= 0L) {
            return List.of();
        }
        return sprache.bau(ParzellenSatz.ABKLINGZEIT, sekunden,
                Einsatz.von("anzahl", String.valueOf(sekunden)));
    }

    /**
     * Nennt, was die Weltarbeit kostet - Verlust in Rot, Fuellung in Grau.
     *
     * <p>Dieselben Saetze fuer das Herausloesen und fuer das ganze Auftrennen. Zwei
     * Fassungen wuerden irgendwann verschiedene Zahlen verschieden benennen.
     */
    void nenneAufwand(Player spieler, Wegbau.Aufwand aufwand) {
        aufwandZeilen(sprache, aufwand).forEach(spieler::sendMessage);
    }

    /**
     * Die Zeilen dazu - keine, eine, zwei oder drei.
     *
     * <p><b>Bei einer Null wird GAR NICHTS gesendet</b>, und darum bleibt diese Wache ein
     * {@code if} und wird kein Ternaer ueber dem Wortlaut: Zusammengefasst stuende dem
     * Spieler "Dabei verschwinden 0 Bloecke von der Flaeche." neben "Auf der Wegflaeche
     * steht nichts".
     *
     * <p><b>Der ganze {@link Wegbau.Aufwand} kommt herein und nicht drei einzelne
     * Werte.</b> Vorher waren es zwei gleichartige {@code int} hintereinander, und ein
     * Tausch an der Aufrufstelle war fuer den Compiler in Ordnung: Der Spieler las dann
     * "Dabei verschwinden 12 Bloecke" und "4928 Fehlstellen werden wieder gefuellt" -
     * genau die Umkehrung, vor der dieses Javadoc warnt. Jetzt gibt es an der
     * Aufrufstelle nur noch einen Wert, und {@code istNichts} kommt aus demselben Satz
     * wie die Zahlen, kann ihnen also nicht widersprechen.
     */
    static List<Component> aufwandZeilen(Sprache sprache, Wegbau.Aufwand aufwand) {
        int verschwindet = aufwand.verschwindet();
        int verfuellt = aufwand.verfuellt();
        boolean istNichts = aufwand.istNichts();
        List<Component> zeilen = new ArrayList<>();
        // "von der Flaeche" und nicht "die auf der Wegflaeche stehen": Gezaehlt wird die
        // ganze Spalte, also auch ein Fremdblock im Schacht darunter. Wer den Satz woertlich
        // nimmt, sucht auf der Oberflaeche und findet nichts - und haelt die rote Zahl fuer
        // einen Fehler.
        if (verschwindet > 0) {
            zeilen.addAll(sprache.bau(ParzellenSatz.AUFWAND_VERSCHWINDET, verschwindet,
                    Einsatz.von("anzahl", String.valueOf(verschwindet))));
        }
        // Getrennt von den Verlusten und in Grau: Hier geht nichts weg, hier kommt etwas
        // hinzu. In einer Zahl zusammengefasst stuende ueber einem leeren Becken "es
        // verschwinden 4.928 Bloecke" - und das Gegenteil waere wahr. "Fehlstelle" und
        // nicht "unter der Flaeche", weil die Oberflaeche selbst dazugehoert.
        if (verfuellt > 0) {
            zeilen.addAll(sprache.bau(ParzellenSatz.AUFWAND_VERFUELLT, verfuellt,
                    Einsatz.von("anzahl", String.valueOf(verfuellt))));
        }
        if (istNichts) {
            zeilen.addAll(sprache.bau(ParzellenSatz.AUFWAND_NICHTS, 1L, Einsatz.keine()));
        }
        return List.copyOf(zeilen);
    }

    /** Die Felder der Gruppe ohne dieses eine. */
    private static List<Parzelle> ohneDasFeld(List<Parzelle> gruppe, Parzelle feld) {
        return gruppe.stream().filter(anderes -> anderes.id() != feld.id()).toList();
    }

    /**
     * Was nach dem Schritt noch Gruppe ist - fuer die Weltarbeit.
     *
     * <p>Unter zwei Feldern ist es keine Gruppe mehr, dann kommt der ganze Weg zurueck.
     */
    private static List<List<Parzelle>> bleibt(List<Parzelle> bleibend) {
        return bleibend.size() < 2 ? List.of() : List.of(bleibend);
    }

    /**
     * Loest das Feld heraus, auf dem der Spieler steht.
     *
     * <p>Bei einer Gruppe aus zwei Feldern trennt es ganz auf: Was uebrig bliebe, waere ein
     * einzelnes Feld, und eine Gruppe aus einem Feld gibt es nicht.
     */
    void herausloesen(Player spieler, int gemeintX, int gemeintZ) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        if (!stehtAuf(spieler, ort, gemeintX, gemeintZ,
                ParzellenSatz.TAT_NICHTS_HERAUSGELOEST)) {
            return;
        }
        // Die Felder VOR dem Loesen holen, wie beim ganzen Auftrennen: Danach sagt die
        // Ablage nicht mehr, welche Flaeche zurueckzubauen waere.
        List<Parzelle> gruppe = buch.gruppenFelder(welt, ort.getBlockX(), ort.getBlockZ());
        var entscheid = buch.herausloesen(welt, spieler.getUniqueId(),
                ort.getBlockX(), ort.getBlockZ());
        if (!entscheid.erteilt()) {
            absage(spieler, entscheid.bescheid());
            return;
        }
        Parzelle feld = entscheid.parzelle().orElseThrow();
        List<Parzelle> bleibend = ohneDasFeld(gruppe, feld);
        herausgeloestZeilen(sprache, gruppe.size(), feld.x(), feld.z(), bleibend.size())
                .forEach(spieler::sendMessage);
        andereDenBoden(spieler, wegbau.rueckbauLauf(gruppe, bleibt(bleibend)),
                ParzellenSatz.BODEN_WEG_IST_ZURUECK, "Zurueckbau " + feld.x() + "/" + feld.z(),
                gruppe);
    }

    /**
     * Herausgeloest - oder, bei einer Gruppe aus zwei Feldern, ganz aufgetrennt.
     *
     * <p>Der Wortlaut des zweiten Falles steht nicht zweimal im Quelltext: Er ist genau
     * derselbe wie beim ganzen Auftrennen und kommt deshalb von dort.
     *
     * @param bleibend wie viele Felder jetzt noch Gruppe sind
     */
    static List<Component> herausgeloestZeilen(Sprache sprache, int felder, int feldX,
                                               int feldZ, int bleibend) {
        if (bleibend < 2) {
            return aufgetrenntZeilen(sprache, felder);
        }
        return sprache.bau(ParzellenSatz.AUFTRENNEN_FELD_ERTEILT, 1L,
                nummer(feldX, feldZ).mit("anzahl", String.valueOf(bleibend)));
    }

    void auftrennen(Player spieler, int gemeintX, int gemeintZ) {
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return;
        }
        Location ort = hier.get();
        if (!stehtAuf(spieler, ort, gemeintX, gemeintZ,
                ParzellenSatz.TAT_NICHTS_AUFGETRENNT)) {
            return;
        }
        // Die Felder VOR dem Auftrennen holen. Danach gehoert keines mehr zu einer Gruppe,
        // und welche Flaeche zurueckzubauen waere, liesse sich nicht mehr feststellen.
        List<Parzelle> gruppe = buch.gruppenFelder(welt, ort.getBlockX(), ort.getBlockZ());
        var entscheid = buch.auftrennen(welt, spieler.getUniqueId(),
                ort.getBlockX(), ort.getBlockZ());
        if (!entscheid.erteilt()) {
            absage(spieler, entscheid.bescheid());
            return;
        }
        aufgetrenntZeilen(sprache, gruppe.size()).forEach(spieler::sendMessage);
        andereDenBoden(spieler, wegbau.rueckbauLauf(gruppe, List.of()),
                ParzellenSatz.BODEN_WEG_IST_ZURUECK,
                "Zurueckbau " + gemeintX + "/" + gemeintZ, gruppe);
    }

    /** Aufgetrennt - aus der Gruppe sind wieder eigene Parzellen geworden. */
    static List<Component> aufgetrenntZeilen(Sprache sprache, int felder) {
        return sprache.bau(ParzellenSatz.AUFTRENNEN_ERTEILT, 1L,
                Einsatz.von("anzahl", String.valueOf(felder)));
    }

    /**
     * Fuehrt die Bodenarbeit aus und sagt, was daraus geworden ist.
     *
     * <p>Die Ablage ist an dieser Stelle schon geaendert, und beides zusammen laesst sich
     * nicht sichern - eine Welt kennt keine Transaktion. Scheitert das Setzen, gilt
     * trotzdem die Ablage: Der Spieler darf dort bauen, es sieht nur noch nicht danach aus.
     * Das ist die harmlose Haelfte des Fehlers, und sie gehoert ins Protokoll, nicht in
     * einen Abbruch - andersherum waere das Geld weg und das Grundstueck nicht da.
     *
     * <p>Seit F37 laeuft die Arbeit durch den {@link Bodenlauf}: Eine kleine Gruppe ist im
     * Befehl fertig, eine grosse in den naechsten Ticks - die Zeile kommt dann nach. Die
     * Klage schreibt der Bodenlauf, mit dem Hinweis auf {@code /freimarken boden}.
     *
     * <p>{@code was} traegt alle Felder der Gruppe: Laeuft die Arbeit ueber mehrere Ticks,
     * steht die Zeile im Protokoll, und nach einem Absturz zeigt sie, um welche Zellen
     * nachzuziehen ist. Eine offene Abschaetzung des Spielers ist jetzt ueberholt und
     * faellt weg - ihre Zeilen kaemen sonst nach der Tat.
     */
    private void andereDenBoden(Player spieler, Wegbau.Lauf<Integer> lauf, Satz gelungen,
                                String was, List<Parzelle> felder) {
        // Das Wortstueck VOR der Arbeit holen: Es kommt aus der Sprachdatei und hat mit dem
        // Gelingen der Weltarbeit nichts zu tun.
        String wort = sprache.wort(gelungen, Einsatz.keine());
        StringBuilder zellen = new StringBuilder(was).append(" (Felder");
        felder.forEach(feld -> zellen.append(' ').append(feld.x()).append('/').append(feld.z()));
        zellen.append(')');
        bodenlauf.verwirf(spieler.getUniqueId());
        // Die Erfolgszeile entsteht erst nach der letzten Spalte: Scheitert eine, darf
        // keine gebaut und keine gesendet werden.
        bodenlauf.stelle(new Bodenlauf.Auftrag(lauf,
                () -> bodenZeilen(sprache, wort, lauf.ergebnis()).forEach(spieler::sendMessage),
                fehler -> bodenFehlerZeilen(sprache).forEach(spieler::sendMessage),
                true, null, zellen.toString()));
    }

    /**
     * Was aus der Bodenarbeit geworden ist.
     *
     * <p>"geaendert" und nicht nur die Zahl: Darin stecken der Weg selbst und das, was
     * geraeumt wurde. Ohne das Wort liest sich "Der Weg ist zurueck (623 Bloecke)", als
     * haette der Weg 623 Bloecke.
     *
     * @param gelungen was gelungen ist - das Wortstueck, das der Zweig mitgibt
     */
    static List<Component> bodenZeilen(Sprache sprache, String gelungen, int geaendert) {
        return sprache.bau(ParzellenSatz.BODEN_GELUNGEN, 1L,
                Einsatz.von("gelungen", gelungen)
                        .mit("anzahl", String.valueOf(geaendert)));
    }

    /** Die Ablage stimmt, die Welt nicht. */
    static List<Component> bodenFehlerZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.BODEN_FEHLER, 1L, Einsatz.keine());
    }

    // --- Kleinteile ------------------------------------------------------------

    /**
     * Ob der Spieler auf der Rasterzelle steht, die im Befehl steht.
     *
     * <p>Die Sicherung gegen einen Schritt zwischen Warnung und Bestaetigung, fuer alle
     * drei Befehle, die etwas Endgueltiges tun. Sie steht an einer Stelle, weil der dritte
     * sie sonst irgendwann nicht bekommt.
     *
     * <p>Gefragt wird nach der Rasterzelle und nicht nach dem zustaendigen Besitz: Beide
     * nennen dieselbe Nummer - {@code zustaendigerBesitz} sucht die Zeile ja bei
     * {@code parzelleX/parzelleZ} -, aber die Rasterzelle braucht keine Abfrage.
     */
    private boolean stehtAuf(Player spieler, Location ort, int gemeintX, int gemeintZ,
                             Satz tat) {
        Rasterplan plan = buch.plan();
        if (plan.parzelleX(ort.getBlockX()) == gemeintX
                && plan.parzelleZ(ort.getBlockZ()) == gemeintZ) {
            return true;
        }
        // Die Tat ist ein WERT aus der Sprachdatei: Vier Zweige geben vier verschiedene
        // mit, und der Satz darum steht nur EINMAL in der Datei.
        stehtNichtAufZeilen(sprache, gemeintX, gemeintZ,
                sprache.wort(tat, Einsatz.keine())).forEach(spieler::sendMessage);
        return false;
    }

    /**
     * Er steht auf einer anderen Zelle, als der Befehl nennt.
     *
     * @param nichtsPassiert was dadurch nicht geschehen ist - das Wortstueck des Zweiges
     */
    static List<Component> stehtNichtAufZeilen(Sprache sprache, int gemeintX, int gemeintZ,
                                               String nichtsPassiert) {
        return sprache.bau(ParzellenSatz.STEHT_NICHT_AUF, 1L,
                nummer(gemeintX, gemeintZ).mit("tat", nichtsPassiert));
    }

    /** Ob dieser Ort in der Markstadt liegt - der eine Vergleich dafuer. */
    private boolean inDerMarkstadt(Location ort) {
        return markstadt.equals(ort.getWorld());
    }

    /**
     * Die Absage an den Spieler: der Satz - und wo ein RANG die Grenze setzt, die Werbung
     * dahinter.
     *
     * <p>Beides hier und nicht an den zehn Aufrufstellen. Ein Hinweis, den neun von zehn
     * Wegen kennen, wirkt auf den zehnten wie ein Zufall, und der Spieler sucht beim
     * naechsten Mal vergeblich danach.
     *
     * <p>Angehaengt wird nur, wo der Rang wirklich der Grund ist. Wer zu wenig Geld hat
     * oder auf dem Weg steht, bekommt keine Werbung - sie wuerde ihm etwas verkaufen
     * wollen, das sein Problem nicht loest.
     */
    void absage(Player spieler, Besitzbuch.Bescheid bescheid) {
        boolean amLimit = anzahl(spieler) >= hoechstzahl(spieler);
        absageZeilen(sprache, bescheid, amLimit, hoechstzahl(spieler),
                gruppenFelder(spieler), wirtschaft.werte().rangWerbung())
                .forEach(spieler::sendMessage);
    }

    /**
     * Der Satz zum Bescheid - und dahinter die Werbung, wo ein Rang der Grund ist.
     *
     * <p>Beide Zahlen kommen herein, obwohl jeder Bescheid hoechstens eine braucht: Welche
     * Zahl in welchen Satz geht, entscheidet der {@code switch} hier - an einer Stelle,
     * die eine Probe unmittelbar aufrufen kann, und nicht am Sendeort.
     *
     * @param amLimit      ob er seine Hoechstzahl schon erreicht hat
     * @param hoechstzahl  wie viele Parzellen sein Rang erlaubt
     * @param gruppenfelder wie viele Felder eine Gruppe haben darf
     * @param rangWerbung  die Zeile aus der Konfiguration, moeglicherweise leer
     */
    static List<Component> absageZeilen(Sprache sprache, Besitzbuch.Bescheid bescheid,
                                        boolean amLimit, int hoechstzahl,
                                        int gruppenfelder, String rangWerbung) {
        // Der switch ueber den WORTLAUT ist weg. Was bleibt, ist die Frage, WELCHE Zahl
        // dieser Bescheid nennt - und die beantwortet das Verzeichnis, nicht dieser
        // Zweig. Zwei Verzweigungen ueber dieselbe Frage laufen irgendwann auseinander.
        long anzahl = switch (Sprachschluessel.zahlquelle(bescheid, amLimit)) {
            case HOECHSTZAHL -> hoechstzahl;
            case GRUPPENFELDER -> gruppenfelder;
            // Kein Satz nennt hier eine Zahl. Die 1 steht fuer die Einzahlform, die
            // Art.SATZ ohnehin nicht kennt - gewaehlt wird nichts.
            case KEINE -> 1L;
        };
        List<Component> zeilen = new ArrayList<>(sprache.bau(
                Sprachschluessel.bescheid(bescheid, amLimit), anzahl,
                Einsatz.von("anzahl", String.valueOf(anzahl))));
        // Die Wache bleibt am Sendeort (Bauplan 5): Angehaengt wird nur, wo der Rang
        // wirklich der Grund ist. Wer zu wenig Geld hat, bekommt keine Werbung - sie
        // wuerde ihm etwas verkaufen wollen, das sein Problem nicht loest.
        if (bescheid == Besitzbuch.Bescheid.GRENZE_ERREICHT
                || bescheid == Besitzbuch.Bescheid.GRUPPE_ZU_GROSS
                || (bescheid == Besitzbuch.Bescheid.NOCH_FREI && amLimit)) {
            zeilen.addAll(werbungZeilen(sprache, rangWerbung));
        }
        return List.copyOf(zeilen);
    }

    /**
     * Die Zeile aus der Konfiguration - einmal, wenn sie gesetzt ist, sonst keine.
     *
     * <p>In Gelb und nicht in Rot: Die Absage darueber ist die Nachricht, das hier ist
     * das Angebot. Zwei rote Zeilen hintereinander liest niemand als zwei Dinge.
     *
     * <p><b>Die Regel steht seit Teil H in {@link Rangwerbung}</b> und nicht mehr hier:
     * Mit den Inseln, den Wolkeninseln und den Freistaedten haengen seither alle fuenf
     * Grenzen am Rang, und damit gibt es drei weitere Absagen, an denen dieselbe Zeile
     * haengen muss. Diese Methode bleibt als der Name, den die vier Parzellenzweige
     * kennen - ein Hinweis, den drei von vier Wegen kennen, wirkt auf den vierten wie ein
     * Zufall.
     */
    static List<Component> werbungZeilen(Sprache sprache, String rangWerbung) {
        return Rangwerbung.zeilen(sprache, ParzellenSatz.RANG_WERBUNG, rangWerbung);
    }

    /** Die Preise, die JETZT gelten - beim Gebrauch geholt, nie in ein Feld kopiert. */
    private Preisstaffel preise() {
        return wirtschaft.werte().preise();
    }

    /**
     * Wo der Spieler steht - aber nur, wenn er in der Markstadt steht.
     *
     * <p>Das ist bewusst die EINZIGE Stelle, an der ein Befehl an Koordinaten kommt. Vorher
     * war die Weltpruefung eine freiwillige Zeile am Anfang jeder Methode, und zwei von
     * sieben hatten sie nicht: Wer in einer anderen Welt stand, veraenderte damit die
     * Markstadt-Parzelle an genau diesen Koordinaten - fremden Besitz, aus einer Welt
     * heraus, in der es keine Parzellen gibt. Jetzt gibt es ohne diese Pruefung keinen Ort,
     * mit dem sich etwas anstellen liesse.
     */
    private Optional<Location> ortInMarkstadt(Player spieler) {
        Location ort = spieler.getLocation();
        if (inDerMarkstadt(ort)) {
            return Optional.of(ort);
        }
        nichtInDerMarkstadtZeilen(sprache).forEach(spieler::sendMessage);
        return Optional.empty();
    }

    /** Parzellen gibt es nur in der einen Welt. */
    static List<Component> nichtInDerMarkstadtZeilen(Sprache sprache) {
        return sprache.bau(ParzellenSatz.NICHT_IN_DER_MARKSTADT, 1L, Einsatz.keine());
    }

    private int anzahl(Player spieler) {
        return buch.parzellenVon(welt, spieler.getUniqueId()).size();
    }

    /**
     * Wie viele Parzellen dieser Spieler haben darf.
     *
     * <p>Ueber Rechte und nicht ueber eine Rangtabelle im Plugin: So legt die
     * Rechteverwaltung die Raenge fest - dieselbe, die auch alles andere regelt - und
     * Freimarken muss von Raengen nichts wissen.
     *
     * <p>Ein Operator bekommt dadurch NICHT von sich aus mehr Parzellen: Gelesen werden die
     * gesetzten Rechte, und {@code freimarken.parzellen.8} ist bei niemandem gesetzt, nur
     * weil er Operator ist. Wer mehr haben soll, bekommt das Recht eingetragen. So gewollt -
     * die Obergrenze ist eine Spielregel und keine Verwaltungsbefugnis.
     */
    private int hoechstzahl(Player spieler) {
        return Rangzahl.ausRecht(spieler, RECHT_ANZAHL, RECHT_EXTRA_ANZAHL,
                wirtschaft.werte().hoechstzahl());
    }

    /**
     * Wie viele Felder eine Gruppe dieses Spielers haben darf.
     *
     * <p>Eine eigene Grenze und bewusst nicht dieselbe wie {@link #hoechstzahl}: Wie viele
     * Parzellen jemand besitzt, bremst das Flaechenhorten; wie viele davon er zu EINEM
     * Grundstueck verbinden darf, entscheidet, wie gross ein einzelnes Bauwerk werden kann.
     */
    private int gruppenFelder(Player spieler) {
        return Rangzahl.ausRecht(spieler, RECHT_GRUPPE, RECHT_EXTRA_GRUPPE,
                wirtschaft.werte().gruppenFelder());
    }

    private static String namen(UUID spieler) {
        String name = Bukkit.getOfflinePlayer(spieler).getName();
        return name != null ? name : spieler.toString().substring(0, 8);
    }

    /**
     * Die Namen als Aufzaehlung - und bei einer leeren Sammlung NICHTS.
     *
     * <p>Hier stand {@code orElse("niemand")}, und damit stand das Wort an zwei Orten: Die
     * Vorlage fuehrt es als {@code parzelle.mitbauer.niemand}, und {@code mitbauerZeilen}
     * holt es dort. Erreichbar war das Literal nicht - beide Aufrufstellen pruefen vorher
     * {@code isEmpty()} -, aber eine kuenftige dritte haette "niemand" gelesen, waehrend
     * die Datei "keiner" sagt. Jetzt gibt es nur eine Quelle fuer dieses Wort, und eine
     * vergessene Wache faellt als leere Stelle im Satz auf, statt stumm richtig zu sein.
     */
    private static String namenListe(Collection<UUID> spieler) {
        return spieler.stream().map(ParzellenBefehle::namen).sorted().reduce(
                (a, b) -> a + ", " + b).orElse("");
    }

    /**
     * Sucht einen Spieler am Namen - ohne ins Netz und ohne durch die Historie zu laufen.
     *
     * <p>Absichtlich NICHT {@code Bukkit.getOfflinePlayer(String)}: Das fragt im Zweifel bei
     * Mojang nach und haelt dabei den ganzen Server an.
     *
     * <p>Und absichtlich nicht mehr {@code Bukkit.getOfflinePlayers()}: Das baute die Liste
     * aller je angemeldeten Spieler bei JEDEM Aufruf neu auf, mit einem {@code getName()}
     * je Eintrag. Ein Spieler, der diesen Befehl mit Zufallsnamen wiederholt, haelt damit
     * den ganzen Server an - ohne Recht, ohne eigene Parzelle, aus jeder Welt heraus.
     * {@code getOfflinePlayerIfCached} schaut nur in den Zwischenspeicher und geht nie ins
     * Netz; der Preis ist, dass ein lange abwesender Spieler nicht gefunden wird, solange
     * ihn niemand nachgeschlagen hat.
     */
    private static Optional<UUID> findeSpieler(String name) {
        // Die Suche selbst steht seit dem 18.11.2026 in Spielername.kennung - samt
        // ihrer teuer erkauften Begruendung, warum sie weder ins Netz geht noch die
        // Liste aller je angemeldeten Spieler aufbaut. WolkeBefehle stellt dieselbe
        // Frage, und zwei Abschriften waeren zwei Ruecksicherungen.
        return Spielername.kennung(name);
    }

    /** Zum Eintragen: wer gerade da ist. */
    private static RequiredArgumentBuilder<CommandSourceStack, String> anwesendeNamen() {
        return Commands.argument("spieler", StringArgumentType.word())
                .suggests((zusammenhang, bauer) -> {
                    Bukkit.getOnlinePlayers().forEach(p -> bauer.suggest(p.getName()));
                    return bauer.buildFuture();
                });
    }

    /**
     * Zum Austragen: wer auf dieser Parzelle steht.
     *
     * <p>Ohne Meldung und ohne {@link #ortInMarkstadt}: Ein Vorschlagsgeber laeuft bei
     * jedem Tastendruck. Eine Absage im Chat waere dort kein Hinweis, sondern Laerm.
     */
    private RequiredArgumentBuilder<CommandSourceStack, String> mitbauerNamen() {
        return Commands.argument("spieler", StringArgumentType.word())
                .suggests((zusammenhang, bauer) -> {
                    if (zusammenhang.getSource().getExecutor() instanceof Player spieler) {
                        Location ort = spieler.getLocation();
                        if (inDerMarkstadt(ort)) {
                            buch.zustaendigerBesitz(welt, ort.getBlockX(), ort.getBlockZ())
                                    .ifPresent(parzelle -> parzelle.mitbauer().stream()
                                            .map(ParzellenBefehle::namen)
                                            .sorted()
                                            .forEach(bauer::suggest));
                        }
                    }
                    return bauer.buildFuture();
                });
    }

    /** {@code /mark tauschen} - was Plan 2.1 "Wechseldeckel sichtbar" nennt. */
    private void zeigeTauschtafel(Player spieler) {
        tauschtafelZeilen(sprache, wechselbuch.auskunft(spieler.getUniqueId()))
                .forEach(spieler::sendMessage);
    }

    /** {@code /mark tauschen kaufen <anzahl>} - Mark hinein, Goldmark heraus. */
    private void kaufeGoldmark(Player spieler, int anzahl) {
        // Die Kurse VOR dem Tausch geholt und mit hineingegeben: Dieselbe Tafel, mit der
        // gerechnet wurde, schreibt auch die Antwort. Zwei Blicke in den
        // Wirtschaftsstand koennten ein Neuladen dazwischen haben - und dann nennte die
        // Absage einen anderen Kurs als die Rechnung.
        Wechselwerte werte = wechselbuch.werte();
        Tauschtext.entscheidZeilen(sprache, werte,
                        wechselbuch.kaufe(spieler.getUniqueId(), anzahl))
                .forEach(spieler::sendMessage);
    }

    /** {@code /mark muenzhaus} - Stand, Wechseldeckel und Katalog. */
    void zeigeMuenztafel(Player spieler) {
        muenzhaustafelZeilen(sprache, muenzhaus.tafel(spieler.getUniqueId()),
                        wechselbuch.auskunft(spieler.getUniqueId()))
                .forEach(spieler::sendMessage);
    }

    /** {@code /mark muenzhaus verlauf} - das GOLDbuch, nicht das Markbuch. */
    void zeigeMuenzverlauf(Player spieler) {
        muenzverlaufZeilen(sprache,
                        muenzhaus.konto(spieler.getUniqueId(), VERLAUF_ZEILEN),
                        wirtschaft.werte().zeit().zone())
                .forEach(spieler::sendMessage);
    }

    /**
     * {@code /mark muenzhaus kaufen <posten>} - die Rueckfrage, noch ohne Buchung.
     *
     * <p>Geprueft wird mit demselben Weg, der danach bucht: Wer hier eine Bedingung nicht
     * erfuellt, erfaehrt es VOR der Bestaetigung und nicht danach.
     */
    private void frageKauf(Player spieler, String posten) {
        kaufZeilen(spieler, posten, false, Optional.empty()).forEach(spieler::sendMessage);
    }

    /** {@code /mark muenzhaus kaufen <posten> bestaetigen} - jetzt wird gebucht. */
    private void kaufePosten(Player spieler, String posten) {
        kaufZeilen(spieler, posten, true, Optional.empty()).forEach(spieler::sendMessage);
    }

    /**
     * {@code /mark muenzhaus kaufen <posten> bestaetigen <stadt>} - Stadtschmuck, gebucht
     * nur fuer die Stadt, die die Rueckfrage genannt hat.
     */
    private void kaufePostenFuerStadt(Player spieler, String posten, String stadt) {
        kaufZeilen(spieler, posten, true, Optional.of(stadt))
                .forEach(spieler::sendMessage);
    }

    /**
     * Die WEICHE zwischen Katalog und Kosmetik - und der Fang um das Kosmetikhaus.
     *
     * <p><b>Der Katalog laeuft unveraendert</b>, auch fuer einen unbekannten Namen und bei
     * geschlossenem Haus: Nur was {@link Kosmetikhaus#kennt}, nimmt den neuen Weg.
     *
     * <p><b>Um jeden Aufruf des Kosmetikhauses steht ein Fang fuer RuntimeException UND
     * LinkageError.</b> Das Haus faengt vor dem Griff nur RuntimeException, wie das
     * Muenzhaus; ein LinkageError aus dem Griff verliesse es. Dann ist ungewiss, ob der
     * Posten angelegt wurde - abgebucht ist aber nichts, die Kasse kommt erst danach. Der
     * Spieler liest genau das, und das Protokoll nennt den Fehlertyp.
     *
     * <p><b>Im Fang steht NUR der Aufruf</b> (samt Standort) [R2, K4-G1]: Protokoll und
     * Satzbau stehen dahinter. Stuenden sie im Fang und wuerfen nach einem gelungenen Kauf,
     * laese der Spieler "abgebucht ist nichts", waehrend abgebucht ist. Die Stufe der
     * Fangzeile haengt am KAUF und nicht am getippten "bestaetigen": Ein Stadtwort, das
     * nicht passt, fragt nur neu, und eine Rueckfrage greift nichts.
     *
     * @param bestaetigt ob der Spieler {@code bestaetigen} getippt hat
     * @param stadtwort  was danach stand - nur bei Stadtschmuck vorgeschrieben
     */
    private List<Component> kaufZeilen(Player spieler, String posten, boolean bestaetigt,
                                       Optional<String> stadtwort) {
        boolean kosmetik;
        try {
            kosmetik = kosmetikhaus.kennt(posten);
        } catch (RuntimeException | LinkageError stoerung) {
            // Vor der Weiche ist noch nichts versucht - darum keine SEVERE-Zeile.
            protokolliereFang(spieler, bestaetigt ? "kaufen" : "fragen", posten, stoerung,
                    false);
            return Kosmetiktext.gestoertZeilen(sprache);
        }
        if (!kosmetik) {
            // DER HEUTIGE WEG DES KATALOGS. Nur ein Stadtwort hinter "bestaetigen" ist
            // neu: Das hat keine Rueckfrage des Katalogs je vorgeschrieben, also wird
            // neu gefragt und nicht gekauft - nach DERSELBEN Regel wie bei der Kosmetik.
            if (bestaetigt && bestaetigungPasst(Optional.empty(), Optional.empty(),
                    stadtwort)) {
                return Muenztext.entscheidZeilen(sprache, posten, muenzhaus.kaufe(
                        spieler.getUniqueId(), posten, vorrat.apply(spieler)));
            }
            return Muenztext.entscheidZeilen(sprache, posten, muenzhaus.pruefe(
                    spieler.getUniqueId(), posten, vorrat.apply(spieler)));
        }
        boolean kaufen = false;
        Kosmetikhaus.Entscheid entscheid;
        try {
            Optional<Parzelle> hier = stadtHier.apply(spieler);
            kaufen = bestaetigt && bestaetigungPasst(
                    muenzhaus.werte().kosmetik().posten(posten), hier, stadtwort);
            entscheid = kaufen
                    ? kosmetikhaus.kaufe(spieler.getUniqueId(), posten, hier)
                    : kosmetikhaus.pruefe(spieler.getUniqueId(), posten, hier);
        } catch (RuntimeException | LinkageError stoerung) {
            protokolliereFang(spieler, kaufen ? "kaufen" : "fragen", posten, stoerung,
                    kaufen);
            return Kosmetiktext.gestoertZeilen(sprache);
        }
        return antwort(spieler, kaufen ? "kaufen" : "fragen", posten, Optional.of(entscheid));
    }

    /**
     * {@code /mark muenzhaus kosmetik} - und {@code tragen} oder {@code ablegen} ohne Namen.
     */
    void zeigeKosmetik(Player spieler) {
        Optional<Kosmetikhaus.Kosmetiktafel> tafel;
        try {
            Optional<Parzelle> hier = stadtHier.apply(spieler);
            tafel = kosmetikhaus.tafel(spieler.getUniqueId(), hier);
        } catch (RuntimeException | LinkageError stoerung) {
            protokolliereFang(spieler, "ansehen", "-", stoerung, false);
            tafel = Optional.empty();
        }
        kosmetiktafelZeilen(sprache, tafel, muenzhaus.werte().an())
                .forEach(spieler::sendMessage);
    }

    /** {@code /mark muenzhaus tragen <posten>} - einen gekauften Posten anlegen. */
    private void trage(Player spieler, String posten) {
        Optional<Kosmetikhaus.Entscheid> entscheid;
        try {
            Optional<Parzelle> hier = stadtHier.apply(spieler);
            entscheid = Optional.of(kosmetikhaus.trage(spieler.getUniqueId(), posten, hier));
        } catch (RuntimeException | LinkageError stoerung) {
            protokolliereFang(spieler, "tragen", posten, stoerung, false);
            entscheid = Optional.empty();
        }
        antwort(spieler, "tragen", posten, entscheid).forEach(spieler::sendMessage);
    }

    /** {@code /mark muenzhaus ablegen <posten>} - einen angelegten Posten ablegen. */
    private void lege(Player spieler, String posten) {
        Optional<Kosmetikhaus.Entscheid> entscheid;
        try {
            Optional<Parzelle> hier = stadtHier.apply(spieler);
            entscheid = Optional.of(kosmetikhaus.lege(spieler.getUniqueId(), posten, hier));
        } catch (RuntimeException | LinkageError stoerung) {
            protokolliereFang(spieler, "ablegen", posten, stoerung, false);
            entscheid = Optional.empty();
        }
        antwort(spieler, "ablegen", posten, entscheid).forEach(spieler::sendMessage);
    }

    /**
     * Protokoll und Saetze zu einem Entscheid des Kosmetikhauses - HINTER dem Fang um den
     * Aufruf [R2, K4-G1], siehe {@link #kaufZeilen}.
     *
     * @param entscheid leer, wenn der Aufruf warf - die Zeile dazu hat der Fang schon
     *                  geschrieben
     */
    private List<Component> antwort(Player spieler, String tat, String posten,
                                    Optional<Kosmetikhaus.Entscheid> entscheid) {
        if (entscheid.isEmpty()) {
            return Kosmetiktext.gestoertZeilen(sprache);
        }
        protokolliere(spieler, tat, posten, entscheid.get());
        List<Component> zeilen = new ArrayList<>(
                Kosmetiktext.entscheidZeilen(sprache, posten, entscheid.get()));
        // [C16] Decke ohne Lederruestung: ein Hinweis dahinter, keine Sperre. Wirft der
        // Stall, faellt nur der Hinweis weg - gekauft und angelegt ist schon.
        zeilen.addAll(Kosmetiktext.deckenhinweis(sprache, entscheid.get(), () -> {
            try {
                return traegtLeder.test(spieler.getUniqueId());
            } catch (RuntimeException fehler) {
                protokoll.warning("[Kosmetik] Decken-Hinweis fuer " + spieler.getName()
                        + ": Stall nicht lesbar - " + fehler.getClass().getSimpleName());
                return true;
            }
        }));
        return zeilen;
    }

    /**
     * Die Protokollzeile zu einem Entscheid des Kosmetikhauses - mit dem Fehlertyp.
     *
     * <p><b>SEVERE, wo Geld oder Besitz ungewiss sind</b>: {@code ZAHLUNG_UNGEWISS} (ob
     * abgebucht wurde, weiss niemand), {@code OHNE_ZAHLUNG} (der Posten ist da, bezahlt
     * ist nichts), {@code GEKAUFT_NICHT_ANGELEGT} mit einem Wurf - und {@code GESTOERT}
     * mit einem Wurf beim KAUFEN [R2, K4-G2]: Warf der Griff, ist der Posten womoeglich
     * schon angelegt (siehe {@code Kosmetikablage.erwirb}), wie beim LinkageError, den der
     * Fang sieht. Die Zeile nennt Spieler, Posten und Preis - damit ist es von Hand
     * nachzusehen. Jede andere Stoerung steht als WARNING da: Ohne Zeile saehe ein
     * Programmfehler im Haus fuer immer aus wie eine schweigende Datenbank.
     *
     * <p>Der TYPNAME gehoert in die Zeile (Notiz fehlertyp-in-die-klage): Die Ablage wirft
     * {@code IllegalStateException} mit "Datenbankfehler ...", jeder andere Typ ist ein
     * Fehler im Plugin.
     */
    private void protokolliere(Player spieler, String tat, String getippt,
                               Kosmetikhaus.Entscheid entscheid) {
        Kosmetikhaus.Bescheid bescheid = entscheid.bescheid();
        boolean kauf = tat.equals("kaufen");
        boolean ungewiss = bescheid == Kosmetikhaus.Bescheid.ZAHLUNG_UNGEWISS
                || bescheid == Kosmetikhaus.Bescheid.OHNE_ZAHLUNG
                || (bescheid == Kosmetikhaus.Bescheid.GEKAUFT_NICHT_ANGELEGT
                        && entscheid.stoerung().isPresent())
                || (bescheid == Kosmetikhaus.Bescheid.GESTOERT && kauf
                        && entscheid.stoerung().isPresent());
        if (!ungewiss && entscheid.stoerung().isEmpty()) {
            return;
        }
        String fehler = entscheid.stoerung()
                .map(wurf -> wurf.getClass().getSimpleName() + ": " + wurf.getMessage())
                .orElse("ohne Fehler");
        String posten = entscheid.posten().map(Kosmetikposten::schluessel).orElse(getippt);
        String stadt = entscheid.stadt()
                .map(eine -> ", fuer die Freistadt " + eine.name() + " (Kasse " + eine.kasse()
                        + ")")
                .orElse("");
        protokoll.log(ungewiss ? Level.SEVERE : Level.WARNING, "[Kosmetik] " + tat + " "
                + bescheid + ": " + spieler.getName() + " (" + spieler.getUniqueId()
                + "), Posten " + posten + ", Preis " + entscheid.preis() + " Goldmark"
                + stadt + " - " + fehler + ". " + folge(bescheid, kauf));
    }

    /** Was die Zeile fuer den Betreiber bedeutet - je Bescheid ein Satz. */
    private static String folge(Kosmetikhaus.Bescheid bescheid, boolean kauf) {
        return switch (bescheid) {
            case ZAHLUNG_UNGEWISS -> "Der Posten gehoert dem Traeger; ob abgebucht wurde,"
                    + " zeigt das Goldbuch des Spielers.";
            case OHNE_ZAHLUNG -> "Der Posten gehoert dem Traeger, abgebucht ist nichts.";
            case GEKAUFT_NICHT_ANGELEGT -> "Gekauft und bezahlt, nur nicht angelegt.";
            case GESTOERT -> kauf ? UNGEWISS_BEIM_KAUF : "Abgebucht ist nichts.";
            default -> "Abgebucht ist nichts.";
        };
    }

    /**
     * Die Folge einer Stoerung beim KAUF - fuer den Fang und fuer GESTOERT mit Wurf. EIN
     * Satz an einer Stelle: Beide Faelle sind derselbe Zustand, ob der Wurf das Haus
     * verlassen hat oder nicht.
     */
    private static final String UNGEWISS_BEIM_KAUF =
            "Ob der Posten schon gehoert, ist ungewiss; abgebucht ist nichts.";

    /**
     * Die Protokollzeile, wenn ein Wurf das Kosmetikhaus VERLASSEN hat - SEVERE beim Kauf.
     *
     * <p>Beim Kauf kann nur der Griff ihn geworfen haben oder etwas davor: Im Fang steht nur
     * der Aufruf, Protokoll und Saetze stehen dahinter. Ob der Posten angelegt wurde, ist
     * dann ungewiss, abgebucht ist nichts. Auf jedem anderen Weg - auch bei einem
     * "bestaetigen", das nur neu fragt - ist es eine WARNING.
     */
    private void protokolliereFang(Player spieler, String tat, String posten,
                                   Throwable stoerung, boolean kauf) {
        protokoll.log(kauf ? Level.SEVERE : Level.WARNING, "[Kosmetik] " + tat
                + " ohne Antwort: " + spieler.getName() + " (" + spieler.getUniqueId()
                + "), Posten " + posten + " - " + stoerung.getClass().getSimpleName() + ": "
                + stoerung.getMessage() + ". " + (kauf ? UNGEWISS_BEIM_KAUF
                : "Abgebucht ist nichts."));
    }

    /** {@code /mark tauschen verkaufen <anzahl>} - Goldmark hinein, Mark heraus. */
    private void verkaufeGoldmark(Player spieler, int anzahl) {
        Wechselwerte werte = wechselbuch.werte();
        Tauschtext.entscheidZeilen(sprache, werte,
                        wechselbuch.verkaufe(spieler.getUniqueId(), anzahl))
                .forEach(spieler::sendMessage);
    }

    /**
     * [43d] Grund der Rastersperre (Rasterwahl.nachDemLaden), sonst {@code null}. Gesetzt
     * EINMAL beim Start; solange er steht, antwortet jeder /parzelle-Zweig mit der Sperre.
     */
    private volatile String rasterSperre;

    /** [43d] Sperrt /parzelle fuer diesen Lauf. */
    void sperren(String grund) {
        this.rasterSperre = grund;
    }

    /** [43d] Wie {@link #fuerSpieler}, aber gesperrt, solange das Raster ungeklaert ist. */
    private Command<CommandSourceStack> fuerParzelle(Consumer<Player> tat) {
        return fuerSpieler(spieler -> {
            if (rasterSperre != null) {
                sprache.sende(spieler, ParzellenSatz.RASTER_GESPERRT, Einsatz.keine());
                return;
            }
            tat.accept(spieler);
        });
    }

    /** [43d] Die Sperre fuer die Zweige mit Nummer oder Name - meldet sie und sagt ja. */
    private boolean gesperrt(CommandContext<CommandSourceStack> zusammenhang) {
        if (rasterSperre == null) {
            return false;
        }
        sprache.sende(zusammenhang.getSource().getSender(), ParzellenSatz.RASTER_GESPERRT,
                Einsatz.keine());
        return true;
    }

    /** Hebt den Spieler aus der Befehlsquelle - alle Zweige hier sind spielerpflichtig. */
    private Command<CommandSourceStack> fuerSpieler(Consumer<Player> tat) {
        return zusammenhang -> {
            if (zusammenhang.getSource().getExecutor() instanceof Player spieler) {
                tat.accept(spieler);
            }
            return Command.SINGLE_SUCCESS;
        };
    }

    /**
     * Wie {@link #fuerSpieler}, zusaetzlich mit Ort und dem eingegebenen Namen.
     *
     * <p>Die Welt wird hier geprueft, VOR allem anderen. Vorher lief die Namensaufloesung
     * zuerst - und damit auch dann, wenn der Spieler in einer Welt stand, in der es keine
     * Parzellen gibt. Der Name wird absichtlich unaufgeloest weitergegeben: Eintragen und
     * Austragen suchen an verschiedenen Stellen.
     */
    private int mitOrtUndName(CommandContext<CommandSourceStack> zusammenhang, OrtUndName tat) {
        if (!(zusammenhang.getSource().getExecutor() instanceof Player spieler)) {
            return Command.SINGLE_SUCCESS;
        }
        Optional<Location> hier = ortInMarkstadt(spieler);
        if (hier.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        tat.fuehreAus(spieler, hier.get(),
                StringArgumentType.getString(zusammenhang, "spieler"));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Wie {@link #fuerSpieler}, zusaetzlich mit der Nummer aus dem Befehl.
     *
     * <p>Die EINE Stelle, an der die zwei Zahlen der Bestaetigung aus Brigadier geholt
     * werden - vier Zweige brauchen sie, und jeder holte sie bis zum 04.11.2026 selbst.
     * Dass die Zweige dahinter nur noch zwei {@code int} nehmen, ist der Zweck: Ein Zweig
     * ohne {@code CommandContext} laesst sich von einer Probe aufrufen, und damit ist
     * pruefbar, was er sendet.
     */
    private int mitNummer(CommandContext<CommandSourceStack> zusammenhang, MitNummer tat) {
        if (zusammenhang.getSource().getExecutor() instanceof Player spieler) {
            tat.fuehreAus(spieler, IntegerArgumentType.getInteger(zusammenhang, "x"),
                    IntegerArgumentType.getInteger(zusammenhang, "z"));
        }
        return Command.SINGLE_SUCCESS;
    }

    @FunctionalInterface
    private interface OrtUndName {
        void fuehreAus(Player spieler, Location ort, String name);
    }

    @FunctionalInterface
    private interface MitNummer {
        void fuehreAus(Player spieler, int gemeintX, int gemeintZ);
    }

    /** Wie {@link #mitNummer}, aber mit der EINEN Zahl des Tauschzweigs. */
    private int mitAnzahl(CommandContext<CommandSourceStack> zusammenhang, MitAnzahl tat) {
        if (zusammenhang.getSource().getExecutor() instanceof Player spieler) {
            tat.fuehreAus(spieler, IntegerArgumentType.getInteger(zusammenhang, "anzahl"));
        }
        return Command.SINGLE_SUCCESS;
    }

    @FunctionalInterface
    private interface MitAnzahl {
        void fuehreAus(Player spieler, int anzahl);
    }

    /** Wie {@link #mitAnzahl}, aber mit dem getippten Postennamen des Muenzhauses. */
    private int mitPosten(CommandContext<CommandSourceStack> zusammenhang, MitPosten tat) {
        if (zusammenhang.getSource().getExecutor() instanceof Player spieler) {
            tat.fuehreAus(spieler, StringArgumentType.getString(zusammenhang, "posten"));
        }
        return Command.SINGLE_SUCCESS;
    }

    @FunctionalInterface
    private interface MitPosten {
        void fuehreAus(Player spieler, String posten);
    }

    /** Wie {@link #mitPosten}, dazu der Name der Stadt aus der Bestaetigung. */
    private int mitPostenUndStadt(CommandContext<CommandSourceStack> zusammenhang,
                                  MitPostenUndStadt tat) {
        if (zusammenhang.getSource().getExecutor() instanceof Player spieler) {
            tat.fuehreAus(spieler, StringArgumentType.getString(zusammenhang, "posten"),
                    StringArgumentType.getString(zusammenhang, "stadt"));
        }
        return Command.SINGLE_SUCCESS;
    }

    @FunctionalInterface
    private interface MitPostenUndStadt {
        void fuehreAus(Player spieler, String posten, String stadt);
    }
}
