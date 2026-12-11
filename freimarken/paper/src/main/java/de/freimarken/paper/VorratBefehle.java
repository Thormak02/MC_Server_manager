package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Drosselablage;
import de.freimarken.kern.Klartext;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.SpeicherDrossel;
import de.freimarken.kern.Vorratsart;
import de.freimarken.kern.Vorratskauf;
import de.freimarken.kern.Vorratswerte;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * {@code /vorrat} - die eigene Verbrauchsware [10.12.2026, A31, A7 Stufe 2]: der Stand,
 * {@code kaufen <ware> [bestaetigen [preis [ladungen]]]} und {@code feuerwerk}. Der
 * Hauptweg ist das Menue am Vorratshaendler im Muenzhaus ({@link Vorratmenue}); seine
 * Knoepfe tippen genau diese Befehle - EIN Weg zum Kauf und EIN Weg zum Zuenden
 * (alle-wege-zur-selben-tat).
 *
 * <p>Der Kauf geht ueber den {@link Vorratskauf} (Goldmark, MUENZHAUS_KAUF), wie die
 * Kosmetik ueber {@code /mark muenzhaus kaufen}: ohne {@code bestaetigen} das Angebot, mit
 * ihm der Kauf. Der Preis hinter {@code bestaetigen} bindet den Kauf an das gesehene
 * Angebot (der Menueknopf gibt ihn immer mit); seit A33 auch die Ladungen je Packung
 * dahinter - weicht eines ab, bucht der Befehl nicht.
 *
 * <p>Der AUSRUF [A32]: {@code ausruf <text>} ruft aus, {@code ausruf} ohne Text oeffnet das
 * Eingabefenster (der Menueknopf tippt genau das). Beide Wege enden in {@link #ausruf} - die
 * EINE Stelle mit allen Pruefungen; ein Menueklick loest kein Befehlsereignis aus, darum
 * fragt sie die Strafwache selbst.
 */
final class VorratBefehle {

    /** Wer /vorrat nutzen darf - jeder (plugin.yml, default true). */
    static final String RECHT = "freimarken.vorrat.nutzen";

    private final Supplier<Vorratskauf> kauf;
    private final Sprache sprache;
    private final Logger protokoll;
    private final Supplier<Set<String>> welten;
    private final Supplier<Effekthand> hand;
    private final Supplier<Instant> uhr;
    private final Function<UUID, List<Component>> stumm;
    /**
     * Der letzte gelungene Ausruf - serverweit; null = in diesem Lauf noch keiner. [A37] Er
     * steht AUCH in der {@link Drosselablage} ({@link #zeiten}), und der Ausruf fragt beide -
     * so setzt ein Neustart den Abstand nicht zurueck.
     */
    private Instant letzterAusruf;
    /** [A37] Die Drosselzeiten - beim Gebrauch gefragt (null: noch nicht gebaut). */
    private final Supplier<Drosselablage> zeiten;
    private volatile Dialogeingabe fenster;
    private volatile Spaeter spaeter;

    /**
     * @param kauf   der Kauf - beim Gebrauch gefragt (null: noch nicht gebaut)
     * @param welten die SCHLUESSEL der Welten, in denen Kosmetik-Feuerwerk zuendet - dieselbe
     *               Liste wie beim Beitrittsfeuerwerk ({@code kosmetik.feuerwerk.welten})
     * @param hand   die Effekthand des Plugins - beim Gebrauch gefragt
     * @param uhr    die Uhr des Ausrufabstands
     * @param stumm  die Absage der Strafwache fuer diesen Spieler - leer, wenn er sprechen
     *               darf (beim Aufruf gelesen)
     * @param zeiten [A37] die Drosselzeiten (Ausruf-Abstand ueber den Neustart) - beim
     *               Gebrauch gefragt
     */
    VorratBefehle(Supplier<Vorratskauf> kauf, Sprache sprache, Logger protokoll,
                  Supplier<Set<String>> welten, Supplier<Effekthand> hand,
                  Supplier<Instant> uhr, Function<UUID, List<Component>> stumm,
                  Supplier<Drosselablage> zeiten) {
        if (kauf == null || sprache == null || protokoll == null || welten == null
                || hand == null || uhr == null || stumm == null || zeiten == null) {
            throw new IllegalArgumentException("/vorrat braucht Kauf, Sprache, Protokoll,"
                    + " Welten, Hand, Uhr, Stummfrage und Drosselzeiten");
        }
        this.zeiten = zeiten;
        this.uhr = uhr;
        this.stumm = stumm;
        this.kauf = kauf;
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.welten = welten;
        this.hand = hand;
    }

    /**
     * Fuer Proben [A37]: die Drosselzeiten nur im Speicher DIESES Exemplars - wie vor A37.
     * Das Plugin nimmt den Aufbau mit der Ablage (Tafel 37a-9).
     */
    VorratBefehle(Supplier<Vorratskauf> kauf, Sprache sprache, Logger protokoll,
                  Supplier<Set<String>> welten, Supplier<Effekthand> hand,
                  Supplier<Instant> uhr, Function<UUID, List<Component>> stumm) {
        this(kauf, sprache, protokoll, welten, hand, uhr, stumm, speicherFuerProben());
    }

    private static Supplier<Drosselablage> speicherFuerProben() {
        Drosselablage eigene = new SpeicherDrossel();
        return () -> eigene;
    }

    LiteralCommandNode<CommandSourceStack> vorrat() {
        return Commands.literal("vorrat")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, this::stand))
                .then(Commands.literal("kaufen")
                        .executes(z -> antworte(z, wer -> nutzung()))
                        .then(Commands.argument("ware", StringArgumentType.word())
                                .executes(z -> antworte(z, wer -> frage(wer,
                                        StringArgumentType.getString(z, "ware"))))
                                .then(Commands.literal("bestaetigen")
                                        .executes(z -> antworte(z, wer -> kaufe(wer,
                                                StringArgumentType.getString(z, "ware"),
                                                -1L, -1)))
                                        .then(Commands.argument("preis",
                                                        LongArgumentType.longArg(0L))
                                                .executes(z -> antworte(z, wer -> kaufe(wer,
                                                        StringArgumentType.getString(z,
                                                                "ware"),
                                                        LongArgumentType.getLong(z,
                                                                "preis"), -1)))
                                                .then(Commands.argument("ladungen",
                                                                IntegerArgumentType.integer(0))
                                                        .executes(z -> antworte(z,
                                                                wer -> kaufe(wer,
                                                                StringArgumentType.getString(
                                                                        z, "ware"),
                                                                LongArgumentType.getLong(z,
                                                                        "preis"),
                                                                IntegerArgumentType.getInteger(
                                                                        z, "ladungen")))))))))
                .then(Commands.literal("feuerwerk")
                        .executes(this::zuende))
                .then(Commands.literal("konfetti")
                        .executes(z -> antworte(z, wer -> konfetti(wer, null)))
                        .then(Commands.literal("an")
                                .executes(z -> antworte(z, wer -> konfetti(wer, true))))
                        .then(Commands.literal("aus")
                                .executes(z -> antworte(z, wer -> konfetti(wer, false)))))
                .then(Commands.literal("ausruf")
                        .executes(this::frageAusruf)
                        .then(Commands.argument("text", StringArgumentType.greedyString())
                                .executes(z -> rufeAus(z,
                                        StringArgumentType.getString(z, "text")))))
                .build();
    }

    /** Das Eingabefenster fuer den Ausruf hereingeben - einmal beim Start. */
    VorratBefehle gibFenster(Dialogeingabe fenster, Spaeter spaeter) {
        if (fenster == null || spaeter == null) {
            throw new IllegalArgumentException("Ohne Fenster und Spaeter kein Eingabefenster");
        }
        this.fenster = fenster;
        this.spaeter = spaeter;
        return this;
    }

    /** {@code /vorrat ausruf} ohne Text und der Menueknopf: das Eingabefenster. */
    private int frageAusruf(CommandContext<CommandSourceStack> z) {
        var sender = z.getSource().getSender();
        if (!(sender instanceof Player spieler)) {
            sprache.bau(VorratSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(sender::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        Vorratskauf k = kauf.get();
        Dialogeingabe f = fenster;
        Spaeter s = spaeter;
        if (k == null || f == null || s == null) {
            nutzung().forEach(spieler::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        Texteingabe eingabe = ausrufeingabe(k.werte().ausruf().laenge());
        spieler.closeInventory();
        s.in(1L, () -> {
            if (spieler.isOnline()) {
                f.frage(spieler, eingabe, List.of(), text -> rufeAus(spieler, text),
                        p -> { });
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    /** Das Fenster des Ausrufs - dieselbe Zeichenregel wie {@link #ausruf}. */
    static Texteingabe ausrufeingabe(int laenge) {
        return new Texteingabe(VorratSatz.AUSRUF_EINGABE_TITEL, VorratSatz.AUSRUF_EINGABE_TEXT,
                Einsatz.von("laenge", laenge), laenge,
                text -> Klartext.eingabeBrauchbar(text, 1, laenge), "");
    }

    private int rufeAus(CommandContext<CommandSourceStack> z, String text) {
        var sender = z.getSource().getSender();
        if (!(sender instanceof Player spieler)) {
            sprache.bau(VorratSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(sender::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        rufeAus(spieler, text);
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die Bukkit-Naht des Ausrufs: an alle, die gerade da sind - ueber die EINE Sendestelle
     * an viele ({@link Festansage#sende}) mit Fang je Empfaenger: ein werfender Spieler
     * nimmt den uebrigen den Ausruf nicht, die Warnzeile nennt ihn.
     */
    private void rufeAus(Player spieler, String text) {
        String name = spieler.getName();
        ausruf(spieler.getUniqueId(), name, text,
                zeilen -> Festansage.sende(Bukkit.getOnlinePlayers(), zeilen,
                        "Vorrat: Ausruf von " + name, "Er gilt als verkuendet.",
                        protokoll::warning))
                .forEach(spieler::sendMessage);
    }

    /**
     * Der Ausruf [A32] - die EINE Stelle fuer Befehl und Fenster. Reihenfolge: Text
     * ({@link Klartext#eingabeBrauchbar}, Laenge aus {@code vorrat.ausruf.laenge}), Strafwache
     * (stumm), serverweiter Abstand, dann GENAU EINE Ladung ueber
     * {@code Vorratsbuch.verbrauche} - sein Rueckgabewert ist der einzige Riegel fuer "keine
     * Ladung". Erst nach der Ladung zaehlt der Abstand neu; jede Absage davor laesst die
     * Ladung UND den Abstand stehen.
     *
     * <p>[A37] Der Abstand gilt ueber den Neustart: der letzte Ausruf ist der spaetere aus
     * diesem Lauf und aus der {@link Drosselablage} (art {@code ausruf}). Ist sie nicht
     * lesbar, ist der Ausruf GESTOERT - VOR der Ladung, es wird nichts verbraucht. Nach der
     * Ladung wird die Zeit gemerkt; scheitert das, bleibt EINE Warnzeile, und der Ausruf geht
     * trotzdem hinaus (die Ladung ist verbraucht) - der Abstand gilt dann nur bis zum
     * Neustart.
     *
     * <p>Wirft das Senden an alle [A32-Befund] (die Naht wirft nur, wenn es KEINEN
     * erreichte), bleiben Ladung und Abstand verbraucht - wie bei Kiste und Konfetti, deren
     * Naht nach dem Verbrauch scheitert: Ein Wurf beim Senden beweist nicht, dass nichts
     * ankam (eine Zeile kann vor dem Wurf durch sein), also ist "zurueck" nie sicher
     * (ungewiss-heisst-vielleicht-gebucht). Der Rufer liest einen eigenen Satz, das
     * Protokoll den Fehlertyp.
     *
     * @param name  der Name des Rufers, wie ihn alle lesen
     * @param anAlle sendet die fertigen Zeilen an alle (Bukkit-Naht)
     * @return die Antwort an den Rufer
     */
    List<Component> ausruf(UUID wer, String name, String roh,
                           Consumer<List<Component>> anAlle) {
        Vorratskauf k = kauf.get();
        if (k == null) {
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        String text = Texteingabe.genormt(roh);
        Vorratswerte.Ausruf werte;
        try {
            werte = k.werte().ausruf();
        } catch (RuntimeException fehler) {
            protokolliere("ausrufen", wer, Vorratsart.AUSRUF.posten(), fehler);
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        if (!Klartext.eingabeBrauchbar(text, 1, werte.laenge())) {
            return sprache.bau(VorratSatz.AUSRUF_UNBRAUCHBAR, 1L,
                    Einsatz.von("laenge", werte.laenge()));
        }
        List<Component> stummZeilen = stumm.apply(wer);
        if (!stummZeilen.isEmpty()) {
            return stummZeilen;
        }
        synchronized (this) {
            Instant jetzt = uhr.get();
            Drosselablage ablage = zeiten.get();
            Instant letzter;
            try {
                if (ablage == null) {
                    throw new IllegalStateException("Drosselzeiten noch nicht gebaut");
                }
                letzter = spaeter(letzterAusruf, ablage.lies(Drosselablage.AUSRUF,
                        Drosselablage.SERVER).orElse(null));
            } catch (RuntimeException fehler) {
                protokolliere("ausrufen", wer, Vorratsart.AUSRUF.posten(), fehler);
                return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
            }
            if (letzter != null) {
                Duration rest = Duration.between(jetzt, letzter.plus(werte.abstand()));
                if (rest.compareTo(Duration.ZERO) > 0) {
                    return sprache.bau(VorratSatz.AUSRUF_ZU_FRUEH, 1L,
                            Einsatz.von("sekunden", sekundenAufgerundet(rest)));
                }
            }
            boolean genommen;
            try {
                genommen = k.buch().verbrauche(wer, Vorratsart.AUSRUF);
            } catch (RuntimeException fehler) {
                protokolliere("ausrufen", wer, Vorratsart.AUSRUF.posten(), fehler);
                return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
            }
            if (!genommen) {
                return sprache.bau(VorratSatz.AUSRUF_KEINE_LADUNG, 1L, Einsatz.keine());
            }
            letzterAusruf = jetzt;
            try {
                ablage.merke(Drosselablage.AUSRUF, Drosselablage.SERVER, jetzt);
            } catch (RuntimeException fehler) {
                protokoll.warning("Vorrat: Ausruf-Abstand nicht abgelegt - "
                        + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                        + ". Er gilt bis zum Neustart nur im Speicher.");
            }
        }
        protokoll.info("Ausruf von " + name + " (" + wer + "): " + text);
        try {
            anAlle.accept(sprache.bau(VorratSatz.AUSRUF_ZEILE, 1L,
                    Einsatz.von("name", name).mit("text", text)));
        } catch (RuntimeException fehler) {
            protokoll.warning("Vorrat: Ausruf von " + name + " (" + wer + ") erreichte"
                    + " niemanden - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Die Ladung ist verbraucht.");
            return sprache.bau(VorratSatz.AUSRUF_VERSAGT, 1L, Einsatz.keine());
        }
        return sprache.bau(VorratSatz.AUSRUF_GESENDET, 1L, Einsatz.keine());
    }

    /**
     * {@code /vorrat konfetti [an|aus]} und der Menueknopf [A33]: ohne Wahl der Stand, sonst
     * schalten. Keine Ladung wird beruehrt; geworfen wird nur im Ziel ({@link Konfettiwurf}).
     *
     * @param an der neue Stand; {@code null}: nur ansehen
     */
    List<Component> konfetti(UUID wer, Boolean an) {
        Vorratskauf k = kauf.get();
        if (k == null) {
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        boolean jetzt;
        try {
            if (an != null) {
                k.buch().schalte(wer, Vorratsart.KONFETTI, an);
            }
            jetzt = k.buch().schalterAn(wer, Vorratsart.KONFETTI);
        } catch (RuntimeException fehler) {
            protokolliere("schalten", wer, Vorratsart.KONFETTI.posten(), fehler);
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        return sprache.bau(jetzt ? VorratSatz.KONFETTI_AN : VorratSatz.KONFETTI_AUS, 1L,
                Einsatz.keine());
    }

    /** Der spaetere zweier Zeitpunkte; null zaehlt nicht. */
    private static Instant spaeter(Instant a, Instant b) {
        if (a == null) {
            return b;
        }
        return b == null || a.isAfter(b) ? a : b;
    }

    /** Die Restzeit fuer die Anzeige - aufgerundet, nie 0. */
    static long sekundenAufgerundet(Duration rest) {
        long ms = rest.toMillis();
        return Math.max(1L, (ms + 999L) / 1000L);
    }

    /** Nur Spieler; die Antwort geht an den Sender. */
    private int antworte(CommandContext<CommandSourceStack> z,
                         Function<UUID, List<Component>> tat) {
        var sender = z.getSource().getSender();
        if (!(sender instanceof Player spieler)) {
            sprache.bau(VorratSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(sender::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        tat.apply(spieler.getUniqueId()).forEach(spieler::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    private int zuende(CommandContext<CommandSourceStack> z) {
        var sender = z.getSource().getSender();
        if (!(sender instanceof Player spieler)) {
            sprache.bau(VorratSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(sender::sendMessage);
            return Command.SINGLE_SUCCESS;
        }
        boolean erlaubt = Effekthand.lage(spieler).erlaubtIn(welten.get());
        feuerwerk(spieler.getUniqueId(), erlaubt,
                kiste -> hand.get().feuerwerk(spieler, kiste))
                .forEach(spieler::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    List<Component> nutzung() {
        return sprache.bau(VorratSatz.NUTZUNG, 1L, Einsatz.keine());
    }

    /** Der Name einer Ware - die Weiche von der Art zum Satz (Verbraucher, GrenzeTest 30). */
    static VorratSatz name(Vorratsart art) {
        return switch (art) {
            case FEUERWERKSKISTE -> VorratSatz.WARE_FEUERWERKSKISTE;
            case AUSRUF -> VorratSatz.WARE_AUSRUF;
            case KONFETTI -> VorratSatz.WARE_KONFETTI;
        };
    }

    private String wort(Vorratsart art) {
        return sprache.wort(name(art), Einsatz.keine());
    }

    /** {@code /vorrat} - je Art eine Zeile mit den Ladungen. */
    List<Component> stand(UUID wer) {
        Vorratskauf k = kauf.get();
        if (k == null) {
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>(sprache.bau(VorratSatz.STAND_KOPF, 1L,
                Einsatz.keine()));
        try {
            for (Vorratsart art : Vorratsart.values()) {
                zeilen.addAll(sprache.bau(VorratSatz.STAND_ZEILE, 1L,
                        Einsatz.von("ware", wort(art)).mit("ladungen",
                                k.buch().ladungen(wer, art))));
            }
        } catch (RuntimeException fehler) {
            protokolliere("ansehen", wer, "-", fehler);
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        zeilen.addAll(nutzung());
        return zeilen;
    }

    /** {@code /vorrat kaufen <ware>} - das Angebot, nichts gebucht. */
    List<Component> frage(UUID wer, String getippt) {
        return entscheide(wer, getippt, k -> art -> k.pruefe(wer, art), "fragen");
    }

    /**
     * {@code /vorrat kaufen <ware> bestaetigen [preis [ladungen]]} - der Kauf. Der Ja-Knopf
     * gibt Preis UND Ladungen mit [A33]; weicht eines ab, bucht der Kauf nicht.
     *
     * @param genannt          der gesehene Preis; unter 0: keiner
     * @param genannteLadungen die gesehenen Ladungen je Packung; unter 0: keine
     */
    List<Component> kaufe(UUID wer, String getippt, long genannt, int genannteLadungen) {
        return entscheide(wer, getippt,
                k -> art -> k.kaufe(wer, art, genannt, genannteLadungen), "kaufen");
    }

    private List<Component> entscheide(UUID wer, String getippt,
                                       Function<Vorratskauf, Function<Vorratsart,
                                               Vorratskauf.Entscheid>> tat, String was) {
        Optional<Vorratsart> art = Vorratsart.von(getippt);
        if (art.isEmpty()) {
            return sprache.bau(VorratSatz.UNBEKANNT, 1L, Einsatz.von("ware", getippt));
        }
        Vorratskauf k = kauf.get();
        if (k == null) {
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        Vorratskauf.Entscheid e;
        Vorratswerte werte;
        try {
            e = tat.apply(k).apply(art.get());
            werte = k.werte();
        } catch (RuntimeException fehler) {
            protokolliere(was, wer, getippt, fehler);
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        return antwort(wer, e, werte);
    }

    /** Je Bescheid eine Antwort; Stoerungen ins Protokoll mit dem Fehlertyp. */
    List<Component> antwort(UUID wer, Vorratskauf.Entscheid e, Vorratswerte werte) {
        String ware = wort(e.art());
        Einsatz einsatz = Einsatz.von("ware", ware).mit("posten", e.art().posten())
                .mit("ladungen", e.ladungen()).mit("preis", sprache.goldmark(e.preis()))
                .mit("bestand", e.bestand())
                .mit("hoechstens", werte.ware(e.art()).hoechstvorrat());
        switch (e.bescheid()) {
            case GEKAUFT -> protokoll.info("Vorrat: " + wer + " kaufte " + e.art().posten()
                    + " (" + e.ladungen() + " Ladungen) fuer " + sprache.goldmark(e.preis()));
            case UNGEWISS -> protokoll.warning("Vorrat: Kauf von " + e.art().posten()
                    + " durch " + wer + " ungewiss - vielleicht gebucht ("
                    + e.stoerung().map(t -> t.getClass().getSimpleName()).orElse("-") + ")");
            case GESTOERT -> protokoll.warning("Vorrat: Kauf von " + e.art().posten()
                    + " durch " + wer + " gestoert, zurueckgerollt - "
                    + e.stoerung().map(t -> t.getClass().getSimpleName() + ": "
                    + t.getMessage()).orElse("-"));
            default -> {
            }
        }
        if (e.bescheid() == Vorratskauf.Bescheid.STEUERSCHULD) {
            return sprache.bau(MarkSatz.STEUERSCHULD_KAUF, 1L, Einsatz.keine());
        }
        return sprache.bau(satz(e.bescheid()), 1L, einsatz);
    }

    /** Die Weiche vom Bescheid zum Satz (ausser der Steuerschuld, die sagt MarkSatz). */
    static VorratSatz satz(Vorratskauf.Bescheid bescheid) {
        return switch (bescheid) {
            case AUS -> VorratSatz.AUS;
            case WARE_AUS -> VorratSatz.WARE_AUS;
            case STEUERSCHULD, GESTOERT -> VorratSatz.GESTOERT;
            case NEUES_ANGEBOT -> VorratSatz.NEUES_ANGEBOT;
            case UEBER_HOECHSTVORRAT -> VorratSatz.UEBER_HOECHSTVORRAT;
            case ZU_WENIG_GOLDMARK -> VorratSatz.ZU_WENIG_GOLDMARK;
            case BEREIT -> VorratSatz.ANGEBOT;
            case GEKAUFT -> VorratSatz.GEKAUFT;
            case UNGEWISS -> VorratSatz.UNGEWISS;
        };
    }

    /**
     * {@code /vorrat feuerwerk} und der Menueknopf: ZUERST der Ort (dieselbe Regel wie das
     * Beitrittsfeuerwerk, {@code Effektlage.erlaubtIn}), dann GENAU EINE Ladung ueber
     * {@code Vorratsbuch.verbrauche} - sein Rueckgabewert ist der einzige Riegel fuer
     * "keine Ladung" -, dann das Feuerwerk am Spieler. Abgewiesen am Ort heisst: keine
     * Ladung verbraucht.
     *
     * @param erlaubt ob hier Kosmetik-Feuerwerk zuenden darf
     * @param zuende  zuendet die Kiste am Spieler (Bukkit-Naht)
     */
    List<Component> feuerwerk(UUID wer, boolean erlaubt,
                              Consumer<Kosmetikposten.Feuerwerk> zuende) {
        Vorratskauf k = kauf.get();
        if (k == null) {
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        if (!erlaubt) {
            return sprache.bau(VorratSatz.FEUERWERK_HIER_NICHT, 1L, Einsatz.keine());
        }
        Kosmetikposten.Feuerwerk kiste;
        boolean genommen;
        try {
            kiste = k.werte().kiste();
            genommen = k.buch().verbrauche(wer, Vorratsart.FEUERWERKSKISTE);
        } catch (RuntimeException fehler) {
            protokolliere("zuenden", wer, Vorratsart.FEUERWERKSKISTE.posten(), fehler);
            return sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine());
        }
        if (!genommen) {
            return sprache.bau(VorratSatz.FEUERWERK_KEINE_LADUNG, 1L, Einsatz.keine());
        }
        try {
            zuende.accept(kiste);
        } catch (RuntimeException fehler) {
            protokoll.warning("Vorrat: Feuerwerk von " + wer + " liess sich nicht zuenden - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ". Die Ladung ist verbraucht.");
            return sprache.bau(VorratSatz.FEUERWERK_VERSAGT, 1L, Einsatz.keine());
        }
        return sprache.bau(VorratSatz.FEUERWERK_GEZUENDET, 1L, Einsatz.keine());
    }

    private void protokolliere(String was, UUID wer, String ware, RuntimeException fehler) {
        protokoll.warning("/vorrat " + was + " " + ware + " von " + wer + " gestoert - "
                + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
    }
}
