package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Berufsablage;
import de.freimarken.kern.Berufsregel;
import de.freimarken.kern.Berufsstand;
import de.freimarken.kern.Berufsstufenbuch;
import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Berufswerte;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Zug;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Der Befehl {@code /beruf} - waehlen, aufgeben, ansehen.
 *
 * <p><b>Kein Wort steht hier.</b> Jede Zeile kommt aus {@link Beruftext}, ihr Wortlaut aus
 * {@code sprache-vorlage.yml} und ihr Vertrag aus {@link BerufSatz}. Diese Datei
 * entscheidet, WAS geschieht, und schickt die Zeilen nur hinaus - derselbe Griff wie bei
 * {@code SpielzeitBefehle} und {@code ParzellenBefehle}.
 *
 * <p><b>Jede Entscheidung faellt in {@link Berufsregel}</b>, also im Kern und ohne Bukkit.
 * Hier steht nur, was danach zu tun ist: buchen, schreiben, senden. Dadurch ist die
 * ganze Regel ohne Server pruefbar, und diese Datei hat keine einzige Bedingung ueber
 * Plaetze, Rollen oder Fristen.
 *
 * <p><b>Die kostenpflichtige Tat ist gesichert</b>, wie {@code /parzelle aufgeben}: Ein
 * {@code /beruf verlassen bergmann} zeigt erst die Rueckfrage, und nur
 * {@code /beruf verlassen bergmann bestaetigen} bucht. Kostet ein Wechsel nichts, faellt
 * die Rueckfrage weg - eine Sicherung vor einer Tat ohne Preis waere nur ein zweiter
 * Tastendruck. Die SPERRFRIST ist dabei kein Grund fuer eine Rueckfrage: Sie steht in der
 * Rueckfrage mit drin, aber ohne Gebuehr gibt es nichts zu bestaetigen - wer aufgibt, will
 * aufgeben.
 *
 * <p>Gebuehr und Ablegen sind ein {@link Zug}.
 */
final class BerufeBefehle {

    /** Wer einen Beruf haben darf - jeder. */
    static final String RECHT = "freimarken.beruf";

    /**
     * Wer eine SPEZIALISIERUNG halten darf.
     *
     * <p>Ein Recht und keine Rangzahl, und das ist eine Entscheidung mit Grund: Raenge sind
     * auf diesem Server Rechte. Eine Rangzahl hier waere eine zweite Quelle fuer dieselbe
     * Frage, und zwei Quellen antworten eines Tages verschieden. Wer den Rang Buerger
     * vergibt, vergibt dieses Recht mit - und wer es anders staffeln will, kann es.
     */
    static final String RECHT_SPEZIALISIERUNG = "freimarken.beruf.spezialisierung";

    /** Wer Berufsstufen sehen und kaufen darf [08.12.2026, E2, J1] - jeder. */
    static final String RECHT_STUFE = "freimarken.beruf.stufe";

    /** Das Wort des Stufenzweigs: {@code /beruf stufe [kaufen <beruf> [bestaetigen]]}. */
    static final String STUFE = "stufe";
    static final String KAUFEN = "kaufen";

    /** Das Wort des Faehigkeitszweigs: {@code /beruf faehigkeit [name]} [J2]. */
    static final String FAEHIGKEIT = "faehigkeit";
    private static final String FAEHIGKEIT_ARGUMENT = "name";

    /** Das Wort, das die bezahlte Tat freigibt - wie bei {@code /parzelle aufgeben}. */
    static final String BESTAETIGEN = "bestaetigen";

    /** Der Name des Argumentes - er steht WOERTLICH in den Saetzen der Sprachdatei. */
    private static final String ARGUMENT = "beruf";

    /**
     * Die Konsole hat keinen Beruf - erste der drei Absagen, die nicht aus dem Urteil
     * kommen.
     *
     * <p>Alle drei stehen hier beieinander und nicht in den Verzweigungen, die sie senden -
     * dieselbe Ordnung wie in {@code SpielzeitBefehle}. Die Absagen AUS DEM URTEIL stehen
     * dagegen in {@link Beruftext#absageZeilen}, wo auch die Zuordnung dazu steht.
     */
    static List<Component> keineKonsoleZeilen(Sprache sprache) {
        return sprache.bau(BerufSatz.ABSAGE_KEINE_KONSOLE, 1L, Einsatz.keine());
    }

    /** Zwei Befehle in derselben Sekunde - es ist nichts passiert. Die zweite. */
    static List<Component> gleichzeitigZeilen(Sprache sprache) {
        return sprache.bau(BerufSatz.ABSAGE_GLEICHZEITIG, 1L, Einsatz.keine());
    }

    /** Die Ablage antwortet nicht - die dritte. */
    static List<Component> nichtLesbarZeilen(Sprache sprache) {
        return sprache.bau(BerufSatz.ABSAGE_NICHT_LESBAR, 1L, Einsatz.keine());
    }

    private final Berufsablage ablage;
    private final Berufsverzeichnis verzeichnis;
    private final Wirtschaftsstand wirtschaft;
    private final Kasse kasse;
    private final Clock uhr;
    private final Logger protokoll;
    private final Sprache sprache;
    private final Zug zug;
    /** Die Berufsstufen [J1] - {@code null} in Proben ohne Stufen: dann sagt der Zweig "aus". */
    private final Berufsstufenbuch stufen;
    /** Das gemerkte Angebot je Spieler - verbraucht beim ersten Bestaetigen. */
    private final java.util.Map<UUID, Berufsstufenbuch.Angebot> angebote =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** Die Faehigkeiten [J2] - {@code null} in Proben ohne: dann sagt der Zweig "aus". */
    private Faehigkeiten faehigkeiten;

    /** Setzt die Faehigkeiten - einmal beim Start, nach der Faehigkeitswache. */
    void setzeFaehigkeiten(Faehigkeiten f) {
        this.faehigkeiten = f;
    }

    /** Was nach einem abgelegten Beruf geschieht (alle Faehigkeiten enden) [J4]. */
    private java.util.function.Consumer<UUID> nachAblegen = wer -> { };

    /** Setzt den Haken nach dem Ablegen - einmal beim Start. */
    void setzeNachAblegen(java.util.function.Consumer<UUID> haken) {
        this.nachAblegen = haken == null ? wer -> { } : haken;
    }

    BerufeBefehle(Berufsablage ablage, Berufsverzeichnis verzeichnis,
                  Wirtschaftsstand wirtschaft, Kasse kasse, Clock uhr, Logger protokoll,
                  Sprache sprache, Zug zug) {
        this(ablage, verzeichnis, wirtschaft, kasse, uhr, protokoll, sprache, zug, null);
    }

    BerufeBefehle(Berufsablage ablage, Berufsverzeichnis verzeichnis,
                  Wirtschaftsstand wirtschaft, Kasse kasse, Clock uhr, Logger protokoll,
                  Sprache sprache, Zug zug, Berufsstufenbuch stufen) {
        this.stufen = stufen;
        this.sprache = sprache;
        this.ablage = ablage;
        this.verzeichnis = verzeichnis;
        this.wirtschaft = wirtschaft;
        this.kasse = kasse;
        this.uhr = uhr;
        this.protokoll = protokoll;
        this.zug = zug;
    }

    /**
     * Der ganze Baum von {@code /beruf} - fertig gebaut, weil er unmittelbar angemeldet
     * wird.
     *
     * <p>Das nackte {@code /beruf} zeigt den Stand und nicht die Liste: Wer den Befehl
     * ohne Zusatz tippt, will meistens wissen, was er selbst ist.
     */
    LiteralCommandNode<CommandSourceStack> beruf() {
        return Commands.literal(ARGUMENT)
                // Ueber getSender() und nicht ueber die Quelle selbst: Nur so antwortet
                // die Pruefung auch fuer einen Stellvertreter in einer Probe.
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(zusammenhang -> rufe(zusammenhang, this::zeigeStand))
                .then(Commands.literal("stand")
                        .executes(zusammenhang -> rufe(zusammenhang, this::zeigeStand)))
                // Die LISTE geht auch an die Konsole: Sie haengt an keinem Spieler,
                // sondern an der Einstellungsdatei. Darum laeuft dieser Zweig nicht durch
                // rufe().
                .then(Commands.literal("liste")
                        .executes(zusammenhang -> {
                            sende(zusammenhang.getSource().getSender(),
                                    Beruftext.listeZeilen(sprache, verzeichnis));
                            return Command.SINGLE_SUCCESS;
                        }))
                // Die Fertigkeiten [C39]: Stufe, Erfahrung, Faehigkeiten je Grundberuf.
                .then(Commands.literal(FERTIGKEITEN)
                        .executes(zusammenhang -> rufe(zusammenhang, this::zeigeFertigkeiten)))
                .then(Commands.literal("waehlen")
                        .then(berufsargument()
                                .executes(zusammenhang -> rufe(zusammenhang,
                                        auftrag -> waehle(auftrag,
                                                getippt(zusammenhang))))))
                .then(Commands.literal("verlassen")
                        .then(berufsargument()
                                .executes(zusammenhang -> rufe(zusammenhang,
                                        auftrag -> verlasse(auftrag,
                                                getippt(zusammenhang), false)))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(zusammenhang -> rufe(zusammenhang,
                                                auftrag -> verlasse(auftrag,
                                                        getippt(zusammenhang), true))))))
                // Die Berufsstufen [J1] - Rueckfall zum Meisterbuch. Jedes Literal hat sein
                // eigenes executes (Lehre literal-verdeckt-sein-argument).
                .then(Commands.literal(STUFE)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_STUFE))
                        .executes(zusammenhang -> rufe(zusammenhang, this::zeigeStufen))
                        .then(Commands.literal(KAUFEN)
                                .executes(zusammenhang -> rufe(zusammenhang,
                                        this::zeigeStufen))
                                .then(berufsargument()
                                        .executes(zusammenhang -> rufe(zusammenhang,
                                                auftrag -> kaufeStufe(auftrag,
                                                        getippt(zusammenhang), false)))
                                        .then(Commands.literal(BESTAETIGEN)
                                                .executes(zusammenhang -> rufe(zusammenhang,
                                                        auftrag -> kaufeStufe(auftrag,
                                                                getippt(zusammenhang),
                                                                true)))))))
                // Die Faehigkeiten [J2] - Rueckfall und Anzeige zur Geste. Derselbe Weg:
                // Faehigkeiten.aktiviere. Das Literal hat sein eigenes executes.
                .then(Commands.literal(FAEHIGKEIT)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_STUFE))
                        .executes(zusammenhang -> faehigkeit(zusammenhang, null))
                        .then(Commands.argument(FAEHIGKEIT_ARGUMENT, StringArgumentType.word())
                                .suggests((zusammenhang, bauer) -> {
                                    if (faehigkeiten != null) {
                                        String anfang = bauer.getRemainingLowerCase();
                                        faehigkeiten.faehigkeiten().zuordnung().values()
                                                .forEach(je -> je.values().forEach(a -> {
                                                    if (a.schluessel().startsWith(anfang)) {
                                                        bauer.suggest(a.schluessel());
                                                    }
                                                }));
                                    }
                                    return bauer.buildFuture();
                                })
                                .executes(zusammenhang -> faehigkeit(zusammenhang,
                                        StringArgumentType.getString(zusammenhang,
                                                FAEHIGKEIT_ARGUMENT)))
                                // Die Wahl [J4b, Feldwerkbank: welche Oberflaeche] - das
                                // Wahlmenue tippt sie; derselbe Weg ueber die Faehigkeiten.
                                .then(Commands.argument(WAHL_ARGUMENT,
                                                StringArgumentType.word())
                                        .executes(zusammenhang -> waehle(zusammenhang,
                                                StringArgumentType.getString(zusammenhang,
                                                        FAEHIGKEIT_ARGUMENT),
                                                StringArgumentType.getString(zusammenhang,
                                                        WAHL_ARGUMENT))))))
                .build();
    }

    /**
     * {@code /fertigkeiten} [P44] - eine eigene Wurzel fuer DIESELBE Uebersicht wie
     * {@code /beruf fertigkeiten}: je Grundberuf Stufe, Erfahrung, freie Faehigkeiten und
     * die naechste Freischaltung. Dasselbe Recht wie {@code /beruf}, dieselbe Methode -
     * kein zweiter Weg, nur ein kuerzerer Name.
     */
    LiteralCommandNode<CommandSourceStack> fertigkeiten() {
        return Commands.literal(FERTIGKEITEN)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(zusammenhang -> rufe(zusammenhang, this::zeigeFertigkeiten))
                .build();
    }

    /**
     * Das Argument mit seiner Vervollstaendigung.
     *
     * <p>Vorgeschlagen werden ALLE Berufe der Einstellungsdatei, auch beim Aufgeben - und
     * das ist eine bewusste Abweichung von "ein Vorschlag, der in einer Absage endet, ist
     * Laerm": Nur die gehaltenen vorzuschlagen heisst, den Stand des Spielers zu lesen,
     * und Brigadier fragt die Vorschlaege bei JEDEM Tastendruck neu. Die Ablage hat keinen
     * Zwischenspeicher - es waere ein Datenbankzugriff je Buchstabe. Mit Teil E bekommt
     * der Beruf einen Zwischenspeicher, und dann ist das hier zu verbessern.
     */
    private RequiredArgumentBuilder<CommandSourceStack, String> berufsargument() {
        return Commands.argument(ARGUMENT, StringArgumentType.word())
                .suggests((zusammenhang, bauer) -> {
                    verzeichnis.vorschlaege(bauer.getRemaining()).forEach(bauer::suggest);
                    return bauer.buildFuture();
                });
    }

    private static String getippt(CommandContext<CommandSourceStack> zusammenhang) {
        return StringArgumentType.getString(zusammenhang, ARGUMENT);
    }

    /**
     * Wer gehandelt hat, wer liest, und was er darf - alles, was ein Zweig braucht.
     *
     * <p>Das Recht steht HIER und wird nicht spaeter nachgefragt: Gefragt werden kann nur
     * ein Sender, und den kennt allein {@link #rufe}. Eine Methode, die es sich aus einer
     * {@link Audience} holt, muesste raten, ob diese ueberhaupt ein Rechteinhaber ist -
     * im Betrieb ginge das gut, und in der ersten Probe mit einem Stellvertreter faellt
     * es um.
     *
     * @param wer               der Spieler, fuer den gehandelt wird (der Executor)
     * @param an                wer die Antwort liest (der Sender) - bei
     *                          {@code /execute as} sind das zwei verschiedene
     * @param darfSpezialisieren ob der SENDER das Recht fuer Spezialisierungen hat. Der
     *                          Sender und nicht der Executor: Wer {@code /execute as}
     *                          benutzt, handelt mit seinen eigenen Rechten
     */
    private record Auftrag(UUID wer, Audience an, boolean darfSpezialisieren) {
    }

    /** Was ein Zweig dieses Befehls tut, wenn ein Spieler ihn getippt hat. */
    private interface Spielerzweig {
        void tue(Auftrag auftrag);
    }

    /**
     * Der eine Weg von einem Zweig zu einer Tat - mit der Pruefung auf die Konsole.
     *
     * <p>Alle fuenf Zweige laufen hier durch. Die Pruefung an fuenf Stellen abzuschreiben
     * waere vier Gelegenheiten, sie zu vergessen - und ein vergessenes Exemplar waere eine
     * Ausnahme in der Konsole statt einer Absage.
     *
     * <p>{@code getExecutor()} und nicht {@code getSender()}: Bei
     * {@code /execute as <spieler> run beruf stand} ist der Executor der Spieler und der
     * Sender die Konsole. Gehandelt wird fuer den Executor, GELESEN wird beim Sender -
     * sonst stuende die Antwort in keinem Fenster.
     */
    private int rufe(CommandContext<CommandSourceStack> zusammenhang, Spielerzweig zweig) {
        CommandSourceStack quelle = zusammenhang.getSource();
        if (!(quelle.getExecutor() instanceof Player spieler)) {
            sende(quelle.getSender(), keineKonsoleZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        zweig.tue(new Auftrag(spieler.getUniqueId(), quelle.getSender(),
                quelle.getSender().hasPermission(RECHT_SPEZIALISIERUNG)));
        return Command.SINGLE_SUCCESS;
    }

    /** Das Argument der Wahl hinter dem Namen einer Faehigkeit [J4b]. */
    static final String WAHL_ARGUMENT = "wahl";

    /** {@code /beruf faehigkeit <name> <wahl>} [J4b]: die Wahl einer Faehigkeit. */
    private int waehle(CommandContext<CommandSourceStack> zusammenhang, String name,
                       String wahl) {
        CommandSourceStack quelle = zusammenhang.getSource();
        if (!(quelle.getExecutor() instanceof Player spieler)) {
            sende(quelle.getSender(), keineKonsoleZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        java.util.Optional<de.freimarken.kern.Faehigkeitsart> art =
                de.freimarken.kern.Faehigkeitsart.von(name);
        if (faehigkeiten == null || art.isEmpty()) {
            sende(quelle.getSender(), sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_UNBEKANNT, 1L,
                    Einsatz.von("eingabe", name)));
            return Command.SINGLE_SUCCESS;
        }
        faehigkeiten.waehle(spieler, art.get(), wahl);
        return Command.SINGLE_SUCCESS;
    }

    /** {@code /beruf faehigkeit [name]} [J2]: ohne Namen die Uebersicht, sonst aktivieren. */
    private int faehigkeit(CommandContext<CommandSourceStack> zusammenhang, String name) {
        CommandSourceStack quelle = zusammenhang.getSource();
        if (!(quelle.getExecutor() instanceof Player spieler)) {
            sende(quelle.getSender(), keineKonsoleZeilen(sprache));
            return Command.SINGLE_SUCCESS;
        }
        if (faehigkeiten == null) {
            sende(quelle.getSender(), sprache.bau(BerufSatz.FAEHIGKEIT_KEINE, 1L,
                    Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        if (name == null) {
            sende(quelle.getSender(), faehigkeiten.uebersicht(spieler));
            return Command.SINGLE_SUCCESS;
        }
        java.util.Optional<de.freimarken.kern.Faehigkeitsart> art =
                de.freimarken.kern.Faehigkeitsart.von(name);
        if (art.isEmpty()) {
            sende(quelle.getSender(), sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_UNBEKANNT, 1L,
                    Einsatz.von("eingabe", name)));
            return Command.SINGLE_SUCCESS;
        }
        faehigkeiten.aktiviere(spieler, art.get());
        return Command.SINGLE_SUCCESS;
    }

    /** {@code /beruf} und {@code /beruf stand}. */
    private void zeigeStand(Auftrag auftrag) {
        UUID wer = auftrag.wer();
        Audience an = auftrag.an();
        Berufsstand stand = gelesen(wer, an);
        if (stand == null) {
            return;
        }
        Berufswerte werte = wirtschaft.werte().berufe();
        sende(an, Beruftext.standZeilen(sprache, verzeichnis, werte, stand,
                Berufsregel.restfrist(werte, stand, uhr.instant())));
    }

    /**
     * {@code /beruf waehlen <beruf>} - kostenlos, darum ohne Rueckfrage.
     *
     * <p>Das Recht fuer Spezialisierungen wird HIER gefragt und nicht in {@code requires}:
     * Ein {@code requires} am Argument verstecke den ganzen Zweig, und wer das Recht nicht
     * hat, laese "unbekannter Befehl" statt des Grundes. Die Regel bekommt die Antwort als
     * Wahrheitswert und entscheidet, an welcher Stelle der Reihenfolge sie zaehlt.
     */
    private void waehle(Auftrag auftrag, String getippt) {
        UUID wer = auftrag.wer();
        Audience an = auftrag.an();
        Berufsstand stand = gelesen(wer, an);
        if (stand == null) {
            return;
        }
        Berufswerte werte = wirtschaft.werte().berufe();
        Berufsregel.Urteil urteil = Berufsregel.pruefeWahl(verzeichnis, werte, stand,
                getippt, auftrag.darfSpezialisieren(), uhr.instant());
        if (!urteil.angenommen()) {
            sende(an, Beruftext.absageZeilen(sprache, urteil, kasse.guthaben(wer)));
            return;
        }
        boolean geschrieben;
        try {
            geschrieben = ablage.waehle(
                    new Berufsablage.Antrag(wer, urteil.beruf(), uhr.instant()), stand);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Beruf nicht waehlbar fuer " + wer, fehler);
            sende(an, nichtLesbarZeilen(sprache));
            return;
        }
        sende(an, geschrieben
                ? Beruftext.gewaehltZeilen(sprache, urteil.beruf())
                : gleichzeitigZeilen(sprache));
    }

    /**
     * {@code /beruf verlassen <beruf> [bestaetigen]} - die einzige Tat, die Geld kostet.
     *
     * <p>Geurteilt wird VOR der Rueckfrage, mit dem Guthaben: So liest ein Spieler, dem das
     * Geld fehlt, das sofort und nicht erst nach dem zweiten Befehl.
     */
    private void verlasse(Auftrag auftrag, String getippt, boolean bestaetigt) {
        UUID wer = auftrag.wer();
        Audience an = auftrag.an();
        Berufsstand stand = gelesen(wer, an);
        if (stand == null) {
            return;
        }
        Berufswerte werte = wirtschaft.werte().berufe();
        long guthaben = kasse.guthaben(wer);
        Berufsregel.Urteil urteil = Berufsregel.pruefeVerlassen(verzeichnis, werte, stand,
                getippt, guthaben, uhr.instant());
        if (!urteil.angenommen()) {
            sende(an, Beruftext.absageZeilen(sprache, urteil, guthaben));
            return;
        }
        if (urteil.kostenpflichtig() && !bestaetigt) {
            sende(an, Beruftext.warnungZeilen(sprache, urteil.beruf(), urteil.kosten(),
                    werte.sperrfrist()));
            return;
        }
        buchen(wer, an, stand, urteil);
    }

    /** Buchen und schreiben in einem {@link Zug}. */
    private void buchen(UUID wer, Audience an, Berufsstand stand,
                        Berufsregel.Urteil urteil) {
        boolean geschrieben;
        try {
            geschrieben = zug.fuehreAus(() -> {
                if (!ablage.verlasse(new Berufsablage.Antrag(wer, urteil.beruf(),
                        uhr.instant()), stand)) {
                    return false;
                }
                if (urteil.kostenpflichtig() && !kasse.abbuchen(wer, urteil.kosten(),
                        Buchungsgrund.BERUF_VERLASSEN)) {
                    throw new IllegalStateException("Nicht gedeckt trotz Pruefung");
                }
                return true;
            });
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Beruf nicht ablegbar fuer " + wer, fehler);
            sende(an, nichtLesbarZeilen(sprache));
            return;
        }
        if (!geschrieben) {
            sende(an, gleichzeitigZeilen(sprache));
            return;
        }
        // Die Wirkungen gehoerten zum alten Stand - sie enden alle, die Abklingzeit bleibt.
        nachAblegen.accept(wer);
        sende(an, Beruftext.verlassenZeilen(sprache, urteil.beruf(), urteil.kosten()));
    }

    /** {@code /beruf fertigkeiten} [C39]. */
    static final String FERTIGKEITEN = "fertigkeiten";

    /** Die Fertigkeiten [C39] - {@code null} in Proben ohne: dann ruhen sie. */
    private Fertigkeitswache fertigkeitswache;

    /** Setzt die Fertigkeitswache [C39] - einmal beim Start. */
    void setzeFertigkeitswache(Fertigkeitswache wache) {
        this.fertigkeitswache = wache;
    }

    /** Die gehaltenen Grundberufe - eine Spezialisierung zaehlt zu ihrem Grundberuf. */
    static List<String> grundberufe(Berufsverzeichnis verzeichnis, Berufsstand stand) {
        java.util.Set<String> je = new java.util.LinkedHashSet<>();
        for (String beruf : stand.berufe()) {
            je.add(verzeichnis.grundberufVon(beruf).orElse(beruf));
        }
        return List.copyOf(je);
    }

    private void zeigeFertigkeiten(Auftrag auftrag) {
        Berufsstand stand = gelesen(auftrag.wer(), auftrag.an());
        if (stand == null) {
            return;
        }
        Fertigkeitswache f = fertigkeitswache;
        if (f == null) {
            sende(auftrag.an(), sprache.bau(BerufSatz.FERTIGKEIT_AUS, 1L, Einsatz.keine()));
            return;
        }
        f.zeige(auftrag.an(), auftrag.wer(), grundberufe(verzeichnis, stand));
    }

    /** {@code /beruf stufe}: je gehaltenem Grundberuf Stufe, Zuschlag und die naechste. */
    private void zeigeStufen(Auftrag auftrag) {
        Berufsstand stand = gelesen(auftrag.wer(), auftrag.an());
        if (stand == null) {
            return;
        }
        if (stufen == null) {
            sende(auftrag.an(), sprache.bau(BerufSatz.STUFE_ABSAGE_AUS, 1L, Einsatz.keine()));
            return;
        }
        java.util.Map<String, Integer> je;
        try {
            je = stufen.stufen(auftrag.wer());
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Berufsstufen nicht lesbar fuer " + auftrag.wer(),
                    fehler);
            sende(auftrag.an(), nichtLesbarZeilen(sprache));
            return;
        }
        sende(auftrag.an(), stufenZeilen(sprache, verzeichnis, stufen.werte(), stand, je));
    }

    /** Die Uebersicht der Stufen - rein, ohne Server. */
    static List<Component> stufenZeilen(Sprache sprache, Berufsverzeichnis verzeichnis,
                                        Berufsstufenwerte werte, Berufsstand stand,
                                        java.util.Map<String, Integer> je) {
        List<Component> zeilen = new java.util.ArrayList<>(
                sprache.bau(BerufSatz.STUFE_KOPF, 1L, Einsatz.keine()));
        boolean einer = false;
        for (String beruf : stand.berufe()) {
            if (!verzeichnis.istGrundberuf(beruf)) {
                continue;
            }
            einer = true;
            int stufe = je.getOrDefault(beruf, 0);
            Berufsstufenwerte.Stufe naechste = werte.stufe(stufe + 1);
            Einsatz e = Einsatz.von("name", Beruftext.name(sprache, beruf))
                    .mit("stufe", stufenname(sprache, werte, stufe))
                    .mit("prozent", werte.lohnProzent(stufe));
            zeilen.addAll(naechste == null
                    ? sprache.bau(BerufSatz.STUFE_ZEILE_HOECHSTE, 1L, e)
                    : sprache.bau(BerufSatz.STUFE_ZEILE, 1L, e
                            .mit("naechste", stufenwort(sprache, naechste))
                            .mit("preis", sprache.betrag(naechste.preis()))
                            .mit("lohn", naechste.lohnProzent())));
        }
        if (!einer) {
            zeilen.addAll(sprache.bau(BerufSatz.STUFE_KEINER, 1L, Einsatz.keine()));
        }
        return zeilen;
    }

    /** Der Name einer erreichten Stufe - "-" fuer keine. */
    static String stufenname(Berufsstufenwerte werte, int stufe) {
        if (stufe <= 0 || werte.stufen().isEmpty()) {
            return "-";
        }
        return gross(werte.stufe(Math.min(stufe, werte.hoechste())).name());
    }

    /**
     * Der Name einer erreichten Stufe aus der Sprachdatei [J1-Rest] - "-" fuer keine. Fehlt
     * die Zeile {@code beruf.stufe.name.<n>}, gilt der Name aus der config.yml.
     */
    static String stufenname(Sprache sprache, Berufsstufenwerte werte, int stufe) {
        if (stufe <= 0 || werte.stufen().isEmpty()) {
            return "-";
        }
        return stufenwort(sprache, werte.stufe(Math.min(stufe, werte.hoechste())));
    }

    /** Das Wort einer Stufe: die Zeile der Sprachdatei, sonst der Config-Name gross. */
    static String stufenwort(Sprache sprache, Berufsstufenwerte.Stufe s) {
        if (s.nummer() >= 1 && s.nummer() <= 9) {
            Stufenname satz = new Stufenname(s.nummer());
            if (sprache.hat(satz)) {
                return sprache.wort(satz, Einsatz.keine());
            }
        }
        return gross(s.name());
    }

    /** Die Faehigkeit einer Stufe - {@code null}, wenn die Sprachdatei keine Zeile hat. */
    static String faehigkeit(Sprache sprache, String beruf, int nummer) {
        if (nummer < 1 || nummer > 9) {
            return null;
        }
        Faehigkeitssatz satz = new Faehigkeitssatz(beruf, nummer);
        return sprache.hat(satz) ? sprache.wort(satz, Einsatz.keine()) : null;
    }

    /**
     * Die Lage beim Zunftmeister [08.12.2026, J1-Rest]: je gehaltener Grundberuf die
     * erreichte Stufe und ALLE Stufen mit Preis, Lohn und Faehigkeit. {@code null}, wenn
     * es keine Stufen gibt (Proben ohne Buch) - dann sagt die Figur "kommt bald". Wirft
     * bei stummer Ablage; das Ortsmenue faengt es.
     */
    Figurmenue.Meisterlage meisterlage(UUID wer, String figur) {
        if (stufen == null) {
            return null;
        }
        Berufsstand stand = ablage.lies(wer);
        java.util.Map<String, Integer> je = stufen.stufen(wer);
        Berufsstufenwerte werte = stufen.werte();
        List<Figurmenue.Meisterberuf> berufe = new java.util.ArrayList<>();
        for (String beruf : stand.berufe()) {
            if (!verzeichnis.istGrundberuf(beruf)) {
                continue;
            }
            int stufe = je.getOrDefault(beruf, 0);
            List<Figurmenue.Meisterstufe> alle = new java.util.ArrayList<>();
            for (Berufsstufenwerte.Stufe s : werte.stufen()) {
                de.freimarken.kern.Faehigkeitsart art = werte.faehigkeiten().art(beruf,
                        s.nummer());
                alle.add(new Figurmenue.Meisterstufe(s.nummer(), stufenwort(sprache, s),
                        sprache.betrag(s.preis()), s.lohnProzent(),
                        faehigkeit(sprache, beruf, s.nummer()), art != null && art.gebaut()));
            }
            berufe.add(new Figurmenue.Meisterberuf(beruf, Beruftext.name(sprache, beruf),
                    stufe, stufenname(sprache, werte, stufe), werte.lohnProzent(stufe),
                    List.copyOf(alle)));
        }
        // Der Fertigkeitsstand [C39] - dieselbe Rechnung wie /beruf fertigkeiten. Ein Fehler
        // dort kostet nur den Eintrag, nie die Seite.
        java.util.Map<String, Figurmenue.Meisterfertigkeit> fertig = java.util.Map.of();
        Fertigkeitswache f = fertigkeitswache;
        if (f != null) {
            try {
                fertig = f.fuerMenue(wer, berufe.stream()
                        .map(Figurmenue.Meisterberuf::schluessel).toList());
            } catch (RuntimeException fehler) {
                fertig = java.util.Map.of();
            }
        }
        return new Figurmenue.Meisterlage(figur, List.copyOf(berufe), fertig);
    }

    /**
     * Die Bestaetigungsseite des Meisterbuchs fragt VOR dem Zeichnen [J1-Rest]: Das Angebot
     * wird hier GEMERKT - Ja tippt dann {@code beruf stufe kaufen <beruf> bestaetigen} und
     * findet es. Leer heisst: gemerkt; sonst die Absage.
     */
    List<Component> frageStufe(UUID wer, String beruf) {
        if (stufen == null) {
            return sprache.bau(BerufSatz.STUFE_ABSAGE_AUS, 1L, Einsatz.keine());
        }
        Berufsstufenbuch.Angebot a;
        try {
            java.util.Set<String> gehalten = new java.util.HashSet<>(ablage.lies(wer).berufe());
            a = stufen.biete(wer, beruf, gehalten, verzeichnis);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Berufsstufe nicht lesbar fuer " + wer, fehler);
            return nichtLesbarZeilen(sprache);
        }
        if (a.gut()) {
            angebote.put(wer, a);
            return List.of();
        }
        return stufenantwort(sprache, a, beruf, false, kasse.guthaben(wer));
    }

    private static String gross(String name) {
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /**
     * {@code /beruf stufe kaufen <beruf> [bestaetigen]}: erst das Angebot (gemerkt), dann
     * genau EINE Buchung. Das gemerkte Angebot wird beim Bestaetigen verbraucht - ein
     * zweites Bestaetigen findet keins und zeigt ein neues Angebot.
     */
    private void kaufeStufe(Auftrag auftrag, String getippt, boolean bestaetigt) {
        UUID wer = auftrag.wer();
        Audience an = auftrag.an();
        if (stufen == null) {
            sende(an, sprache.bau(BerufSatz.STUFE_ABSAGE_AUS, 1L, Einsatz.keine()));
            return;
        }
        // Kaufen nur beim Zunftmeister [J2-Nachzug] - VOR dem Verbrauch des gemerkten
        // Angebots: Ein Fehlversuch aus der Ferne laesst das Angebot stehen.
        if (!beimZunftmeister(wer)) {
            sende(an, sprache.bau(BerufSatz.STUFE_ABSAGE_ORT, 1L, Einsatz.keine()));
            return;
        }
        Berufsstand stand = gelesen(wer, an);
        if (stand == null) {
            return;
        }
        String beruf = verzeichnis.aufgeloest(getippt).orElse(getippt);
        java.util.Set<String> gehalten = new java.util.HashSet<>(stand.berufe());
        Berufsstufenbuch.Angebot a;
        try {
            a = bestaetigt
                    ? stufen.kaufe(wer, beruf, gehalten, verzeichnis, angebote.remove(wer))
                    : stufen.biete(wer, beruf, gehalten, verzeichnis);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Berufsstufe nicht kaufbar fuer " + wer, fehler);
            sende(an, nichtLesbarZeilen(sprache));
            return;
        }
        if (a.gut() && !bestaetigt) {
            angebote.put(wer, a);
        }
        if (a.bescheid() == Berufsstufenbuch.Bescheid.NEUES_ANGEBOT) {
            // Das neue Angebot ist jetzt das gemerkte - erst ein weiteres Bestaetigen bucht.
            angebote.put(wer, new Berufsstufenbuch.Angebot(Berufsstufenbuch.Bescheid.GUT,
                    a.beruf(), a.bisher(), a.naechste(), a.preis()));
        }
        sende(an, stufenantwort(sprache, a, getippt, bestaetigt, kasse.guthaben(wer)));
    }

    /** Die Antwort auf Angebot oder Kauf - EINE Stelle, rein, ohne Server. */
    static List<Component> stufenantwort(Sprache sprache, Berufsstufenbuch.Angebot a,
                                         String getippt, boolean gekauft, long guthaben) {
        String name = Beruftext.name(sprache, a.beruf());
        return switch (a.bescheid()) {
            case GUT -> gekauft
                    ? sprache.bau(BerufSatz.STUFE_GEKAUFT, 1L, Einsatz.von("name", name)
                            .mit("stufe", stufenwort(sprache, a.naechste()))
                            .mit("lohn", a.naechste().lohnProzent())
                            .mit("betrag", sprache.betrag(a.preis())))
                    : angebotZeilen(sprache, a, name);
            case NEUES_ANGEBOT -> angebotZeilen(sprache, a, name);
            case AUS -> sprache.bau(BerufSatz.STUFE_ABSAGE_AUS, 1L, Einsatz.keine());
            case KEIN_GRUNDBERUF -> sprache.bau(BerufSatz.STUFE_ABSAGE_KEIN_GRUNDBERUF, 1L,
                    Einsatz.von("eingabe", getippt));
            case NICHT_GEHALTEN -> sprache.bau(BerufSatz.STUFE_ABSAGE_NICHT_GEHALTEN, 1L,
                    Einsatz.von("name", name));
            case HOECHSTE_STUFE -> sprache.bau(BerufSatz.STUFE_ABSAGE_HOECHSTE, 1L,
                    Einsatz.von("name", name));
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case ZU_WENIG_GELD -> sprache.bau(BerufSatz.STUFE_ABSAGE_GELD, 1L,
                    Einsatz.von("betrag", sprache.betrag(a.preis()))
                            .mit("guthaben", sprache.betrag(guthaben)));
            case VERALTET -> gleichzeitigZeilen(sprache);
            case UNGEWISS -> sprache.bau(BerufSatz.STUFE_ABSAGE_UNGEWISS, 1L, Einsatz.keine());
        };
    }

    /** Wo gekauft werden darf; {@code null} = ueberall (Proben ohne Welt). */
    private volatile java.util.function.Predicate<UUID> kaufort;

    /**
     * Setzt die Ortsfrage des Stufenkaufs [J2-Nachzug] - einmal beim Start. Die Frage
     * selbst ist {@link Meisterbuchpult#inReichweite}.
     */
    void setzeKaufort(java.util.function.Predicate<UUID> frage) {
        this.kaufort = frage;
    }

    /** Ob er in Reichweite des Zunftmeisters (oder des Pults) steht. */
    boolean beimZunftmeister(UUID wer) {
        java.util.function.Predicate<UUID> k = kaufort;
        return k == null || k.test(wer);
    }

    /** Ob ein Angebot fuer diesen Spieler gemerkt ist - fuer das Meisterbuch. */
    boolean hatAngebot(UUID wer) {
        return angebote.containsKey(wer);
    }

    private static List<Component> angebotZeilen(Sprache sprache, Berufsstufenbuch.Angebot a,
                                                 String name) {
        return sprache.bau(BerufSatz.STUFE_ANGEBOT, 1L, Einsatz.von("name", name)
                .mit("naechste", stufenwort(sprache, a.naechste()))
                .mit("preis", sprache.betrag(a.preis()))
                .mit("lohn", a.naechste().lohnProzent())
                .mit("schluessel", a.beruf()));
    }

    /**
     * Den Stand lesen - oder die Absage senden und {@code null} zurueckgeben.
     *
     * <p>Alle vier Zweige brauchen ihn, und alle vier muessen denselben Ausgang nehmen,
     * wenn die Ablage nicht antwortet. Vier Abschriften waeren drei Gelegenheiten, den
     * Fang zu vergessen - und dann liest ein Spieler eine Ausnahme im Chat.
     */
    private Berufsstand gelesen(UUID wer, Audience an) {
        try {
            return ablage.lies(wer);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Berufe nicht lesbar fuer " + wer, fehler);
            sende(an, nichtLesbarZeilen(sprache));
            return null;
        }
    }

    /** Der eine Sendeweg - damit eine Probe ihn mitschreiben kann. */
    private static void sende(Audience an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }
}
