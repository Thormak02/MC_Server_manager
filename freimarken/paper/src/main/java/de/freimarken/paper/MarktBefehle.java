package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Marktwerte;
import de.freimarken.kern.Shopablage;
import de.freimarken.kern.Warenprobe;
import de.freimarken.kern.Warensuche;
import de.freimarken.kern.Werbebuch;
import de.freimarken.kern.Werbung;
import de.freimarken.kern.Wirtschaftsstand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Der Befehl {@code /markt} - die Staende des Bundes ansehen.
 *
 * <p><b>Kein Wort steht hier.</b> Jede Zeile kommt aus {@link Markttext}, ihr Wortlaut aus
 * {@code sprache-vorlage.yml} und ihr Vertrag aus {@link MarktSatz} - derselbe Griff wie
 * bei {@code BerufeBefehle} und {@code ParzellenBefehle}.
 *
 * <p><b>Dieser Befehl ist am 10.11.2026 zweimal kleiner geworden und hat dabei seinen
 * Gegenstand gewechselt.</b>
 *
 * <ol>
 *   <li><b>{@code verkaufen} fiel weg</b> [entschieden 08.11.2026]: Verkauft wird am
 *       SCHILD. Ein Markt, den man von ueberall bedienen kann, ist ein Menue - wer
 *       einmal weiss, dass der Befehl geht, geht nie wieder hin, und das gebaute
 *       Gebaeude ist Zierde.</li>
 *   <li><b>Das SORTIMENT fiel weg</b> [entschieden 10.11.2026], mit einem Satz des
 *       Betreibers: "es kann ja nur ge- und verkauft werden, wofuer es ein Schild gibt."
 *       Die Tafel {@code bundesmarkt.ankauf} war ein zweites Tor hinter dem Schild und
 *       verbot genau das, was er wollte - alles freizugeben.</li>
 * </ol>
 *
 * <p>Was {@code /markt} seither zeigt, ist darum nicht mehr eine Liste aus der Datei,
 * sondern <b>die Staende selbst</b>: wo sie stehen, was sie handeln, zu welchem Preis.
 * Das ist dieselbe Auskunft, die {@code /shop liste} fuer die eigenen Laeden gibt - und
 * sie ist gebaut wie jene, samt Seiten und derselben Seitengroesse
 * ({@code handel.zeilen-je-seite}). Die Rechnung dahinter teilen beide
 * ({@code Seitenregel}): Vier der zwoelf Einspritzungen gegen {@code /shop liste} sassen
 * in genau diesen drei Zeilen, und die zweite Liste soll sie nicht neu einsammeln.
 *
 * <p><b>Der Bundesmarkt ist damit erst wirklich ein ORT.</b> Vorher stand hier eine
 * Weltpruefung, die das nachbilden sollte; sie ist mit {@code verkaufen} gegangen. Ein
 * Schild steht, wo es steht - und diese Liste sagt, wo.
 *
 * <p>Die LISTE darf man ueberall ansehen: Sie nennt Orte und Preise, und wer wissen will,
 * ob sich der Weg lohnt, soll nicht erst hingehen muessen.
 */
final class MarktBefehle {

    /** Wer die Staende des Bundesmarktes ansehen darf - jeder. */
    static final String RECHT = "freimarken.markt";

    /** Das Wort, unter dem der Befehl steht. */
    static final String ARGUMENT = "markt";

    private final Shopablage shops;
    private final Wirtschaftsstand wirtschaft;
    private final Kasse kasse;
    private final Clock uhr;
    private final Sprache sprache;
    private final Logger protokoll;
    /** Das Werbebuch fuer die Haendler-Tipps - beim Gebrauch gefragt; null = kein Block. */
    private final Supplier<Werbebuch> werbung;
    /** Die Naht fuer die Suche: welcher Gegenstand eine Ware ist [11.12.2026]. */
    private final Function<Warenprobe, String> gegenstand;
    /** Der Anbieter einer Suchzeile: Spielername zu einer Kennung [12.12.2026]. */
    private final Function<java.util.UUID, String> anbieter;
    /** Ob eine Ware eine Besonderheit hat (Name, Verzauberung) [12.12.2026]. */
    private final java.util.function.Predicate<Warenprobe> besonders;
    /**
     * [R50 D50] Wie eine Welt in einer Zeile heisst: Schluessel (freimarken:markstadt) zu
     * {@code welten.WELT.anzeigename}. Ohne Hereingabe der Schluessel selbst; die Anmeldung gibt
     * ihn beim Start herein.
     */
    private volatile Function<String, String> weltname = welt -> welt;

    /** [R50 D50] Die Anzeigenamen der Welten hereingeben - einmal beim Start. */
    MarktBefehle mitWeltnamen(Function<String, String> weltname) {
        if (weltname != null) {
            this.weltname = weltname;
        }
        return this;
    }

    /**
     * @param shops die Shopablage - der Bundesmarkt steht darin, nicht in der Datei.
     *              Dahinter liegt der Zwischenspeicher, also der Arbeitsspeicher und
     *              nicht das Netz
     */
    MarktBefehle(Shopablage shops, Wirtschaftsstand wirtschaft, Kasse kasse, Clock uhr,
                 Sprache sprache, Logger protokoll) {
        this(shops, wirtschaft, kasse, uhr, sprache, protokoll, () -> null);
    }

    /**
     * @param werbung woher das Werbebuch kommt (Haendler-Tipps); liefert es {@code null},
     *                fehlt der Block
     */
    MarktBefehle(Shopablage shops, Wirtschaftsstand wirtschaft, Kasse kasse, Clock uhr,
                 Sprache sprache, Logger protokoll, Supplier<Werbebuch> werbung) {
        this(shops, wirtschaft, kasse, uhr, sprache, protokoll, werbung,
                Shopware::materialVon, Spielername::von, MarktBefehle::hatBesonderheit);
    }

    /**
     * Ob eine Ware eine Besonderheit hat: lesbar, aber kein schlichter Gegenstand wie in
     * {@code /give} - dieselbe Unterscheidung wie {@code Shopware.gegenstand}.
     */
    static boolean hatBesonderheit(Warenprobe ware) {
        try {
            return Shopware.materialVon(ware) != null && Shopware.gegenstand(ware).isEmpty();
        } catch (RuntimeException unlesbar) {
            return false;
        }
    }

    /**
     * @param gegenstand die Naht der Suche - welcher Gegenstand eine Ware ist; im Spiel
     *                   {@code Shopware::materialVon}, in den Proben eine Tafel
     */
    MarktBefehle(Shopablage shops, Wirtschaftsstand wirtschaft, Kasse kasse, Clock uhr,
                 Sprache sprache, Logger protokoll, Supplier<Werbebuch> werbung,
                 Function<Warenprobe, String> gegenstand) {
        this(shops, wirtschaft, kasse, uhr, sprache, protokoll, werbung, gegenstand,
                wer -> wer.toString().substring(0, 8), ware -> false);
    }

    /**
     * @param anbieter  Spielername zu einer Kennung - fuer die Suchzeile [12.12.2026]
     * @param besonders ob eine Ware eine Besonderheit hat - fuer die Suchzeile
     */
    MarktBefehle(Shopablage shops, Wirtschaftsstand wirtschaft, Kasse kasse, Clock uhr,
                 Sprache sprache, Logger protokoll, Supplier<Werbebuch> werbung,
                 Function<Warenprobe, String> gegenstand,
                 Function<java.util.UUID, String> anbieter,
                 java.util.function.Predicate<Warenprobe> besonders) {
        if (anbieter == null || besonders == null) {
            throw new IllegalArgumentException("Anbieter- und Besonderheitsnaht sind"
                    + " Pflicht");
        }
        this.anbieter = anbieter;
        this.besonders = besonders;
        if (gegenstand == null) {
            throw new IllegalArgumentException("Die Naht der Warensuche ist Pflicht");
        }
        this.gegenstand = gemerkt(gegenstand);
        if (werbung == null) {
            throw new IllegalArgumentException("Die Werbequelle ist Pflicht");
        }
        this.werbung = werbung;
        if (shops == null || wirtschaft == null || kasse == null || uhr == null
                || sprache == null || protokoll == null) {
            throw new IllegalArgumentException("Shopablage, Wirtschaftsstand, Kasse,"
                    + " Uhr, Sprache und Protokoll sind Pflicht");
        }
        this.shops = shops;
        this.wirtschaft = wirtschaft;
        this.kasse = kasse;
        this.uhr = uhr;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /**
     * Der Befehlsbaum - ein Zweig mit einer Seitenzahl.
     *
     * <p>{@code liste} steht zweimal da, als Wort und als blosses {@code /markt}: Das
     * Wort gehoert in die Vervollstaendigung, damit sichtbar ist, was es gibt, und
     * {@code /markt} allein soll nicht mit einer Hilfe antworten, wenn es nur eine
     * Antwort gibt.
     *
     * <p><b>Zwei {@code executes} am Seitenzweig</b>, und das ist keine Doppelung:
     * Brigadier kennt keine optionalen Argumente - ohne das erste waere {@code /markt
     * liste} ohne Zahl ein unbekannter Befehl. Dieselbe Form wie bei
     * {@code /shop liste}.
     */
    LiteralCommandNode<CommandSourceStack> markt() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(zusammenhang -> zeigeListe(zusammenhang, 1))
                .then(Commands.literal("liste")
                        .executes(zusammenhang -> zeigeListe(zusammenhang, 1))
                        .then(Commands.argument("seite",
                                        IntegerArgumentType.integer(1))
                                .executes(zusammenhang -> zeigeListe(zusammenhang,
                                        IntegerArgumentType.getInteger(zusammenhang,
                                                "seite")))))
                // DIE SUCHE [11.12.2026]. Das Wort traegt ein eigenes executes: Ohne
                // Gegenstand kaeme sonst die englische Meldung von Brigadier.
                .then(Commands.literal("suchen")
                        .executes(zusammenhang -> sucheHinweis(zusammenhang))
                        .then(Commands.argument("gegenstand", StringArgumentType.word())
                                .suggests((zusammenhang, vorschlag) -> {
                                    String angefangen = vorschlag.getRemainingLowerCase();
                                    for (String name : vorschlaege()) {
                                        if (name.startsWith(angefangen)) {
                                            vorschlag.suggest(name);
                                        }
                                    }
                                    return vorschlag.buildFuture();
                                })
                                .executes(zusammenhang -> suche(zusammenhang,
                                        StringArgumentType.getString(zusammenhang,
                                                "gegenstand")))))
                .build();
    }

    /**
     * Wie viele Waren sich die Naht merkt [B40]. Eine Ware ist unveraenderlich, ihr
     * Gegenstand also auch; ohne Merker lief bei JEDEM Tastendruck der Vervollstaendigung
     * je Shop eine Deserialisierung durch den DataFixer, auf dem Hauptfaden.
     */
    static final int GEMERKTE_WAREN = 4096;

    /** Die Naht mit Gedaechtnis - je Ware einmal gefragt, solange sie im Merker steht. */
    static Function<Warenprobe, String> gemerkt(Function<Warenprobe, String> naht) {
        java.util.Map<Warenprobe, java.util.Optional<String>> merker =
                java.util.Collections.synchronizedMap(
                        new java.util.LinkedHashMap<>(64, 0.75f, true) {
                            @Override
                            protected boolean removeEldestEntry(
                                    java.util.Map.Entry<Warenprobe,
                                            java.util.Optional<String>> aelteste) {
                                return size() > GEMERKTE_WAREN;
                            }
                        });
        return ware -> {
            java.util.Optional<String> gemerkt = merker.get(ware);
            if (gemerkt == null) {
                gemerkt = java.util.Optional.ofNullable(naht.apply(ware));
                merker.put(ware, gemerkt);
            }
            return gemerkt.orElse(null);
        };
    }

    /** Die Gegenstaende fuer die Vervollstaendigung - leer bei einer Stoerung. */
    List<String> vorschlaege() {
        try {
            return Warensuche.gegenstaende(shops.alle(), gegenstand);
        } catch (RuntimeException stoerung) {
            return List.of();
        }
    }

    private int sucheHinweis(CommandContext<CommandSourceStack> zusammenhang) {
        zusammenhang.getSource().getSender().sendMessage(
                sprache.eineZeile(MarktSatz.SUCHE_HINWEIS, Einsatz.keine()));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * {@code /markt suchen <gegenstand>} - jeder darf, auch von der Konsole: Die Antwort
     * nennt Orte und Preise und kennt den Fragenden nicht.
     */
    int suche(CommandContext<CommandSourceStack> zusammenhang, String gesucht) {
        var wer = zusammenhang.getSource().getSender();
        List<Kistenshop> treffer;
        try {
            treffer = Warensuche.finde(shops.alle(), gesucht, gegenstand);
        } catch (RuntimeException stoerung) {
            protokoll.log(Level.WARNING, "Die Warensuche nach " + gesucht
                    + " ist gestoert.", stoerung);
            wer.sendMessage(sprache.eineZeile(MarktSatz.GESTOERT, Einsatz.keine()));
            return 0;
        }
        String wort = gesucht.toLowerCase(Locale.ROOT);
        for (Component zeile : Markttext.suchZeilen(sprache, wort, treffer,
                wirtschaft.werte().handel().zeilenJeSeite(), anbieter,
                wirtschaft.werte().handel().bundWort(), besonders, weltname)) {
            wer.sendMessage(zeile);
        }
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Zeigt eine Seite der Staende - und was heute noch zu holen ist.
     *
     * <p>Der SPIELER ist Pflicht, obwohl die Staende nichts von ihm wissen: Die letzte
     * Zeile nennt seinen heutigen Rest, und ein Rest ohne Spieler ist keine Zahl. Eine
     * eigene uebersetzte Zeile dafuer gibt es nicht - wer auf der Konsole tippt, ist der
     * Betreiber.
     */
    private int zeigeListe(CommandContext<CommandSourceStack> zusammenhang, int seite) {
        if (!(zusammenhang.getSource().getSender() instanceof Player wer)) {
            zusammenhang.getSource().getSender().sendMessage(
                    Component.text("Der Bundesmarkt braucht einen Spieler."));
            return Command.SINGLE_SUCCESS;
        }
        List<Kistenshop> staende;
        try {
            staende = staende();
        } catch (RuntimeException stoerung) {
            // Ein eigener Satz und nicht die leere Liste: Eine Stoerung, die wie "es
            // steht kein Schild" aussieht, laesst einen Spieler auf einen Markt warten,
            // der dasteht. Dieselbe Entscheidung wie bei /shop liste.
            protokoll.log(Level.WARNING, "Die Staende des Bundes sind nicht lesbar -"
                    + " " + wer.getName() + " bekommt eine Absage.", stoerung);
            sende(wer, List.of(sprache.eineZeile(MarktSatz.GESTOERT, Einsatz.keine())));
            return 0;
        }
        // ZWEI Faenge und nicht einer, und dazwischen die Frage nach dem Deckel. Bis zum
        // 20.11.2026 stand beides in einem try: Fiel die KASSE aus, las der Spieler "die
        // Staende liessen sich nicht lesen" - und die Staende lagen fertig daneben. Ohne
        // Deckel wurde die Kasse ausserdem umsonst gefragt, und ihr Ausfall nahm eine
        // Liste weg, fuer die es gar keine Zahl braucht.
        // EINMAL gelesen und an beide Stellen gegeben: Der Riegel hier entscheidet, ob
        // die Kasse ueberhaupt gefragt wird, und der Zweig in Markttext, welche letzte
        // Zeile entsteht. Zwei Lesungen koennten sich unterscheiden, und dann waere
        // gefragt, was niemand braucht - oder eine Zahl fehlte, die gebraucht wird.
        Marktwerte markt = wirtschaft.werte().markt();
        OptionalLong heuteSchon = OptionalLong.empty();
        if (markt.gedeckelt()) {
            try {
                heuteSchon = OptionalLong.of(Markttag.heuteSchon(kasse, wirtschaft, uhr,
                        wer.getUniqueId()));
            } catch (RuntimeException stoerung) {
                protokoll.log(Level.WARNING, "Der Tagesdeckel ist nicht lesbar - "
                        + wer.getName() + " bekommt die Liste ohne die Restzeile.",
                        stoerung);
            }
        }
        // Die Haendler-Tipps oben, nur auf Seite 1 - und VOR den fruehen Rueckwegen der
        // Liste: Ein frischer Server ohne Bundstand soll die Tipps trotzdem zeigen.
        // Eigener Fang: Eine Werbestoerung nimmt die Bundliste nicht weg.
        if (seite == 1) {
            try {
                sende(wer, Markttext.tippZeilen(sprache, tipps(), weltname));
            } catch (RuntimeException stoerung) {
                protokoll.log(Level.WARNING, "Die Haendler-Tipps sind nicht lesbar - "
                        + wer.getName() + " bekommt die Liste ohne sie.", stoerung);
            }
        }
        sende(wer, Markttext.listeZeilen(sprache, staende, seite,
                wirtschaft.werte().handel().zeilenJeSeite(), markt, heuteSchon, weltname));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Alle Staende des Bundes - in der Ordnung der Ablage.
     *
     * <p>Gefiltert wird mit {@link Kistenshop#demBund()}, der benannten Frage des Kerns,
     * und nicht mit einem eigenen {@code besitzer() == null}: Ein Bundshop hat keinen
     * Besitzer, und wer das an zwei Stellen selbst nachbaut, bekommt eines Tages zwei
     * Antworten. <b>Beide Richtungen stehen in der Liste</b> - ein Stand, an dem der
     * Bund verkauft, gehoert so gut zum Markt wie einer, an dem er ankauft; was er tut,
     * sagen seine zwei Preisstuecke in der Zeile.
     *
     * <p>Die Reihenfolge kommt aus {@code Shopablage.alle()} und damit aus
     * {@code Kistenshop.NACH_STELLE} - Welt, dann x, y, z, numerisch. Bei einer Liste
     * auf Seiten entscheidet die Ordnung, WAS auf Seite eins landet, und sie soll fuer
     * jeden dieselbe sein.
     */
    private List<Kistenshop> staende() {
        List<Kistenshop> gefunden = new ArrayList<>();
        for (Kistenshop shop : shops.alle()) {
            if (shop.demBund()) {
                gefunden.add(shop);
            }
        }
        return gefunden;
    }

    /** Die laufenden Hervorhebungen, deren Shop noch steht - leer ohne Werbebuch. */
    private List<Kistenshop> tipps() {
        Werbebuch buch = werbung.get();
        if (buch == null || !buch.werte().an()) {
            return List.of();
        }
        return stehende(buch, shops);
    }

    /**
     * Die Tipps als Shops: Das Werbebuch filtert mit {@link #beworbener} VOR dem Rotieren,
     * hier wird jede uebrig gebliebene Zeile nur noch ihrem Shop zugeordnet.
     */
    static List<Kistenshop> stehende(Werbebuch buch, Shopablage shops) {
        List<Kistenshop> l = new ArrayList<>();
        for (Werbung w : buch.tipps(w -> beworbener(w, shops) != null)) {
            Kistenshop shop = beworbener(w, shops);
            if (shop != null) {
                l.add(shop);
            }
        }
        return l;
    }

    /**
     * DIE Regel, ob eine Hervorhebung noch zaehlt - an EINER Stelle: am Schild steht ein
     * Kistenshop, er ist kein Bundstand, und er gehoert dem, der die Werbung bezahlt hat. Ein
     * abgerissener oder weitergegebener Shop faellt weg (keine Erstattung, siehe Entwurf C4);
     * setzt ein anderer Spieler an dieselbe Stelle einen Shop, wirbt nicht fremdes Geld fuer ihn.
     *
     * @return der beworbene Shop, sonst {@code null}
     */
    static Kistenshop beworbener(Werbung w, Shopablage shops) {
        Kistenshop shop = shops.anDemSchild(w.welt(), w.x(), w.y(), w.z());
        if (shop == null || shop.demBund() || !w.spieler().equals(shop.besitzer())) {
            return null;
        }
        return shop;
    }

    private void sende(Player wer, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            wer.sendMessage(zeile);
        }
    }
}
