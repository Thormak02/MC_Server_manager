package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Terminbuch;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /termine} - der Kalender (Plan 15). Was wann geht, entscheidet {@link Terminbuch}.
 *
 * <p>Geld hat sein eigenes Recht: Wer Termine leitet, zahlt damit noch nichts aus.
 */
final class TerminBefehle {

    static final String RECHT = "freimarken.termine";
    static final String RECHT_LEITEN = "freimarken.termine.leiten";
    static final String RECHT_PREIS = "freimarken.termine.preis";

    static final String ARGUMENT = "termine";

    private final Terminbuch buch;
    private final Sprache sprache;
    private final InstantSource uhr;
    private final Blocktext.Namensgeber namen;
    private final Function<String, UUID> kennung;
    private final BiFunction<UUID, String, List<Component>> stumm;
    private final Supplier<? extends Collection<? extends Player>> alle;
    private final Logger protokoll;

    /**
     * @param kennung {@code null} fuer einen Namen, der hier nie gespielt hat
     * @param stumm   was ein Stummgeschalteter statt seiner Chatzeile liest, leer = er darf
     */
    TerminBefehle(Terminbuch buch, Sprache sprache, InstantSource uhr,
                  Blocktext.Namensgeber namen, Function<String, UUID> kennung,
                  BiFunction<UUID, String, List<Component>> stumm,
                  Supplier<? extends Collection<? extends Player>> alle, Logger protokoll) {
        this.buch = buch;
        this.sprache = sprache;
        this.uhr = uhr;
        this.namen = namen;
        this.kennung = kennung;
        this.stumm = stumm;
        this.alle = alle;
        this.protokoll = protokoll;
    }

    /** Jedes Literal mit Argument antwortet auch ohne - sonst tut es Brigadier, auf englisch. */
    LiteralCommandNode<CommandSourceStack> termine() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(this::zeigeAlle)
                .then(Commands.literal("zeigen")
                        .executes(this::zeigeAlle)
                        .then(nummerArgument().executes(this::zeigeEinen)))
                .then(Commands.literal("dabei")
                        .executes(this::zeigeAlle)
                        .then(nummerArgument().executes(z -> melde(z, true))))
                .then(Commands.literal("doch-nicht")
                        .executes(this::zeigeAlle)
                        .then(nummerArgument().executes(z -> melde(z, false))))
                .then(Commands.literal("neu")
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_LEITEN))
                        .executes(z -> hinweis(z, TerminSatz.LEITEN_HINWEIS))
                        .then(textArgument().executes(this::neu)))
                .then(Commands.literal("beschreiben")
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_LEITEN))
                        .executes(z -> hinweis(z, TerminSatz.LEITEN_HINWEIS))
                        .then(nummerArgument().executes(z -> hinweis(z, TerminSatz.LEITEN_HINWEIS))
                                .then(textArgument().executes(this::beschreibe))))
                .then(Commands.literal("verschieben")
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_LEITEN))
                        .executes(z -> hinweis(z, TerminSatz.LEITEN_HINWEIS))
                        .then(nummerArgument().executes(z -> hinweis(z, TerminSatz.LEITEN_HINWEIS))
                                .then(textArgument().executes(this::verschiebe))))
                .then(Commands.literal("dauer")
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_LEITEN))
                        .executes(z -> hinweis(z, TerminSatz.LEITEN_HINWEIS))
                        .then(nummerArgument().executes(z -> hinweis(z, TerminSatz.LEITEN_HINWEIS))
                                .then(textArgument().executes(this::dauer))))
                .then(Commands.literal("absagen")
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_LEITEN))
                        .executes(z -> hinweis(z, TerminSatz.LEITEN_HINWEIS))
                        .then(nummerArgument().executes(z -> antworte(z, nummer(z),
                                buch.sageAb(nummer(z), uhr.instant())))))
                .then(Commands.literal("preis")
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_PREIS))
                        .executes(z -> hinweis(z, TerminSatz.PREIS_HINWEIS))
                        .then(nummerArgument().executes(z -> hinweis(z, TerminSatz.PREIS_HINWEIS))
                                .then(Commands.argument("spieler", StringArgumentType.word())
                                        .suggests((z, bauer) -> AnfragenBefehle
                                                .schlageNamenVor(z.getSource(), bauer))
                                        .executes(z -> hinweis(z, TerminSatz.PREIS_HINWEIS))
                                        .then(Commands.argument("mark",
                                                        LongArgumentType.longArg(1L))
                                                .executes(this::preis)))))
                .then(Commands.literal("entfernen")
                        .requires(quelle -> quelle.getSender()
                                .hasPermission(BundBefehle.RECHT_VERWALTEN))
                        .executes(z -> hinweis(z, TerminSatz.ENTFERNEN_HINWEIS))
                        .then(nummerArgument().executes(this::entferne)))
                .build();
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Long> nummerArgument() {
        return Commands.argument("nummer", LongArgumentType.longArg(1L));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> textArgument() {
        return Commands.argument("text", StringArgumentType.greedyString());
    }

    private static long nummer(CommandContext<CommandSourceStack> z) {
        return LongArgumentType.getLong(z, "nummer");
    }

    private static String text(CommandContext<CommandSourceStack> z) {
        return StringArgumentType.getString(z, "text");
    }

    private int zeigeAlle(CommandContext<CommandSourceStack> z) {
        return lies(z, () -> {
            List<Termin> termine = buch.kommende(uhr.instant());
            List<Component> zeilen = new ArrayList<>(satz(TerminSatz.KOPF, Einsatz.keine()));
            for (Termin termin : termine) {
                zeilen.addAll(satz(termin.abgesagt() ? TerminSatz.ZEILE_ABGESAGT
                        : TerminSatz.ZEILE, werte(termin)));
            }
            // [R49b F49b] Der Drachenabend - aus gegner.yml, nicht aus der Datenbank.
            List<Component> drache = drachenabendZeilen();
            zeilen.addAll(drache);
            if (termine.isEmpty() && drache.isEmpty()) {
                zeilen.addAll(satz(TerminSatz.LEER, Einsatz.keine()));
            }
            termine.stream().filter(termin -> !termin.fest()).findFirst().ifPresent(termin ->
                    zeilen.addAll(satz(TerminSatz.FUSS, nummerwert(termin.nummer()))));
            return zeilen;
        });
    }

    private int zeigeEinen(CommandContext<CommandSourceStack> z) {
        return lies(z, () -> {
            Optional<Terminbuch.Auskunft> gefunden = buch.zeige(nummer(z));
            if (gefunden.isEmpty()) {
                return satz(TerminSatz.UNBEKANNT, nummerwert(nummer(z)));
            }
            Termin termin = gefunden.get().termin();
            List<Component> zeilen = new ArrayList<>(satz(termin.abgesagt()
                    ? TerminSatz.ZEILE_ABGESAGT : TerminSatz.ZEIGEN_KOPF, werte(termin)));
            if (!termin.beschreibung().isEmpty()) {
                zeilen.addAll(satz(TerminSatz.ZEIGEN_TEXT,
                        Einsatz.von("text", termin.beschreibung())));
            }
            if (!termin.fest()) {
                int dabei = gefunden.get().anmeldungen();
                zeilen.addAll(sprache.bau(TerminSatz.ZEIGEN_DABEI, dabei,
                        Einsatz.von("anzahl", dabei)));
            }
            for (Terminablage.Preis preis : gefunden.get().preise()) {
                zeilen.addAll(satz(TerminSatz.ZEIGEN_PREIS,
                        Einsatz.von("spieler", namen.von(preis.spieler()))
                                .mit("preis", sprache.betrag(preis.mark()))));
            }
            return zeilen;
        });
    }

    private int melde(CommandContext<CommandSourceStack> z, boolean an) {
        if (!(z.getSource().getSender() instanceof Player wer)) {
            return sende(z, satz(TerminSatz.NUR_SPIELER, Einsatz.keine()));
        }
        return antworte(z, nummer(z), an
                ? buch.meldeAn(nummer(z), wer.getUniqueId(), uhr.instant())
                : buch.meldeAb(nummer(z), wer.getUniqueId(), uhr.instant()));
    }

    private int hinweis(CommandContext<CommandSourceStack> z, TerminSatz welcher) {
        return sende(z, satz(welcher, Einsatz.keine()));
    }

    private int neu(CommandContext<CommandSourceStack> z) {
        // Auf neu nennt keine Antwort ohne Termin eine Nummer.
        return darfSchreiben(z) ? antworte(z, 0L, buch.neu(wer(z), text(z), uhr.instant()))
                : Command.SINGLE_SUCCESS;
    }

    private int beschreibe(CommandContext<CommandSourceStack> z) {
        return darfSchreiben(z) ? antworte(z, nummer(z),
                buch.beschreibe(nummer(z), text(z), uhr.instant())) : Command.SINGLE_SUCCESS;
    }

    private int verschiebe(CommandContext<CommandSourceStack> z) {
        return darfSchreiben(z) ? antworte(z, nummer(z),
                buch.verschiebe(nummer(z), text(z), uhr.instant())) : Command.SINGLE_SUCCESS;
    }

    private int dauer(CommandContext<CommandSourceStack> z) {
        return antworte(z, nummer(z), buch.dauer(nummer(z), text(z), uhr.instant()));
    }

    private int entferne(CommandContext<CommandSourceStack> z) {
        Terminbuch.Entscheid entscheid = buch.entferne(nummer(z));
        if (entscheid.bescheid() == Terminbuch.Bescheid.ENTFERNT) {
            protokoll.info(z.getSource().getSender().getName() + " hat Termin " + nummer(z)
                    + " entfernt.");
        }
        return antworte(z, nummer(z), entscheid);
    }

    private int preis(CommandContext<CommandSourceStack> z) {
        String name = StringArgumentType.getString(z, "spieler");
        UUID empfaenger = kennung.apply(name);
        if (empfaenger == null) {
            return sende(z, satz(TerminSatz.PREIS_WER, Einsatz.von("name", name)));
        }
        long mark = LongArgumentType.getLong(z, "mark");
        Terminbuch.Entscheid entscheid = buch.preis(wer(z), nummer(z), empfaenger, mark,
                uhr.instant());
        String vorgang = "Termin " + nummer(z) + ": " + z.getSource().getSender().getName()
                + " gibt " + namen.von(empfaenger) + " (" + empfaenger + ") "
                + sprache.betrag(mark);
        if (entscheid.bescheid() == Terminbuch.Bescheid.PREIS_UNGEWISS) {
            protokoll.warning(vorgang + " - UNGEWISS, ob es gebucht ist.");
        }
        if (entscheid.bescheid() != Terminbuch.Bescheid.BEZAHLT) {
            return antworte(z, nummer(z), entscheid);
        }
        protokoll.info(vorgang + ".");
        List<Component> ansage = satz(TerminSatz.PREIS_ANSAGE,
                Einsatz.von("spieler", namen.von(empfaenger))
                        .mit("preis", sprache.betrag(mark))
                        .mit("titel", entscheid.termin().orElseThrow().titel()));
        alle.get().forEach(einer -> sende(einer, ansage));
        return z.getSource().getSender() instanceof Player ? Command.SINGLE_SUCCESS
                : sende(z, ansage);
    }

    /** Ein Titel steht bei jedem im Chat - also schreibt ihn kein Stummgeschalteter. */
    private boolean darfSchreiben(CommandContext<CommandSourceStack> z) {
        if (!(z.getSource().getSender() instanceof Player wer)) {
            return true;
        }
        List<Component> absage = stumm.apply(wer.getUniqueId(), wer.getName());
        sende(wer, absage);
        return absage.isEmpty();
    }

    private static UUID wer(CommandContext<CommandSourceStack> z) {
        return z.getSource().getSender() instanceof Player spieler ? spieler.getUniqueId() : null;
    }

    private int antworte(CommandContext<CommandSourceStack> z, long nummer,
                         Terminbuch.Entscheid entscheid) {
        entscheid.fehler().ifPresent(this::melde);
        return sende(z, antwort(entscheid, entscheid.termin().map(this::werte)
                .orElseGet(() -> nummerwert(nummer))));
    }

    private List<Component> antwort(Terminbuch.Entscheid entscheid, Einsatz werte) {
        return switch (entscheid.bescheid()) {
            case ANGELEGT -> satz(TerminSatz.ANGELEGT, werte);
            case GEAENDERT -> satz(TerminSatz.GEAENDERT, werte);
            case ABGESAGT -> satz(TerminSatz.ABGESAGT, werte);
            case ENTFERNT -> satz(TerminSatz.ENTFERNT, werte);
            case DABEI -> satz(TerminSatz.DABEI, werte);
            case SCHON_DABEI -> satz(TerminSatz.SCHON_DABEI, werte);
            case DOCH_NICHT -> satz(TerminSatz.DOCH_NICHT, werte);
            // Die Ansage an alle ist die Antwort.
            case BEZAHLT -> List.of();
            case ANGABE_TAG -> satz(TerminSatz.ANGABE_TAG, werte);
            case ANGABE_UHRZEIT -> satz(TerminSatz.ANGABE_UHRZEIT, werte);
            case VERGANGEN -> satz(TerminSatz.VERGANGEN, werte);
            case ZU_WEIT -> satz(TerminSatz.ZU_WEIT, werte);
            case OHNE_TITEL -> satz(TerminSatz.OHNE_TITEL, werte);
            case TEXT_UNBRAUCHBAR -> satz(TerminSatz.TEXT_UNBRAUCHBAR,
                    Einsatz.von("titellaenge", Termin.LAENGSTER_TITEL)
                            .mit("textlaenge", Termin.LAENGSTE_BESCHREIBUNG));
            case DAUER_UNBRAUCHBAR -> satz(TerminSatz.DAUER_UNBRAUCHBAR, werte);
            case ZU_VIELE -> sprache.bau(TerminSatz.ZU_VIELE, buch.werte().hoechstensOffen(),
                    Einsatz.von("grenze", buch.werte().hoechstensOffen()));
            case UNBEKANNT -> satz(TerminSatz.UNBEKANNT, werte);
            case FEST -> satz(TerminSatz.DABEI_WETTBEWERB, werte);
            case SCHON_BEGONNEN -> satz(TerminSatz.SCHON_BEGONNEN, werte);
            case VORBEI -> satz(TerminSatz.VORBEI, werte);
            case PREIS_AUS -> satz(TerminSatz.PREIS_AUS, werte);
            case PREIS_SELBST -> satz(TerminSatz.PREIS_SELBST, werte);
            case PREIS_FRIST -> satz(TerminSatz.PREIS_FRIST, werte);
            case PREIS_DECKEL -> satz(TerminSatz.PREIS_DECKEL,
                    Einsatz.von("rest", sprache.betrag(entscheid.rest())));
            case PREIS_UNGEWISS -> satz(TerminSatz.PREIS_UNGEWISS, werte);
            case GESTOERT -> satz(TerminSatz.GESTOERT, werte);
        };
    }

    /** Die Lesewege des Buchs reichen den Wurf der Ablage weiter. */
    private int lies(CommandContext<CommandSourceStack> z, Supplier<List<Component>> was) {
        List<Component> zeilen;
        try {
            zeilen = was.get();
        } catch (RuntimeException gestoert) {
            melde(gestoert);
            zeilen = satz(TerminSatz.GESTOERT, Einsatz.keine());
        }
        return sende(z, zeilen);
    }

    private void melde(Throwable fehler) {
        protokoll.log(Level.WARNING, "Der Kalender antwortet nicht: "
                + fehler.getClass().getSimpleName(), fehler);
    }

    private Einsatz werte(Termin termin) {
        return Termintext.werte(sprache, termin, buch.zone());
    }

    /** Als Text: In einen Befehl gehoert 1234 und nicht 1.234. */
    private static Einsatz nummerwert(long nummer) {
        return Einsatz.von("nummer", Long.toString(nummer));
    }

    private List<Component> satz(TerminSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    private int sende(CommandContext<CommandSourceStack> z, List<Component> zeilen) {
        sende(z.getSource().getSender(), zeilen);
        return Command.SINGLE_SUCCESS;
    }

    private static void sende(Audience an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }

    // ------------------------------------------------------------------ [R49b F49b]

    /** Der naechste Drachenabend als Text (Ortszeit) - oder null ohne Drachenabend. */
    private volatile Supplier<String> drachenabend = () -> null;

    /** Die Zeile "Drachenabend" [R49b F49b] - vom Plugin nach dem Start der Drachenwache. */
    void gibDrachenabend(Supplier<String> termin) {
        this.drachenabend = termin == null ? () -> null : termin;
    }

    /** Die Zeile "Drachenabend" fuer /termine [R49b F49b] - leer ohne Drachenabend. */
    List<Component> drachenabendZeilen() {
        String termin;
        try {
            termin = drachenabend.get();
        } catch (RuntimeException fehler) {
            return List.of();
        }
        return termin == null || termin.isBlank() ? List.of()
                : sprache.bau(heuteBesiegt() ? GegnerSatz.DRACHE_TERMINE_BESIEGT
                        : heuteVorbei() ? GegnerSatz.DRACHE_TERMINE_VORBEI // [R52 B52]
                        : GegnerSatz.DRACHE_TERMINE, 1L, Einsatz.von("termin", termin));
    }

    // ------------------------------------------------------------------ [R50 B50]

    /** Ob der Drachenabend heute schon besiegt ist - vom Plugin (Drachenwache, Speicher). */
    private volatile java.util.function.BooleanSupplier drachenBesiegt = () -> false;

    /** "Heute schon besiegt" [R50 B50] - vom Plugin nach dem Start der Drachenwache. */
    void gibDrachenBesiegt(java.util.function.BooleanSupplier besiegt) {
        this.drachenBesiegt = besiegt == null ? () -> false : besiegt;
    }

    /** Eine Stoerung heisst "nicht besiegt" - die Zeile bleibt dann die alte [R50 B50]. */
    private boolean heuteBesiegt() {
        try {
            return drachenBesiegt.getAsBoolean();
        } catch (RuntimeException fehler) {
            return false;
        }
    }

    // ------------------------------------------------------------------ [R52 B52]

    /** Ob der Drachenabend heute vorbei ist (gefallen, Topf verfallen) - vom Plugin. */
    private volatile java.util.function.BooleanSupplier drachenVorbei = () -> false;

    /** "Heute vorbei" [R52 B52] - vom Plugin, dieselbe Drachenwache wie die Wartin. */
    void gibDrachenVorbei(java.util.function.BooleanSupplier vorbei) {
        this.drachenVorbei = vorbei == null ? () -> false : vorbei;
    }

    /** Eine Stoerung heisst "nicht vorbei" - die Zeile bleibt dann die alte [R52 B52]. */
    private boolean heuteVorbei() {
        try {
            return drachenVorbei.getAsBoolean();
        } catch (RuntimeException fehler) {
            return false;
        }
    }
}
