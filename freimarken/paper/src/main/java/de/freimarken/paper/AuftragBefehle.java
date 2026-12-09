package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /auftrag} - das Team-Werkzeug fuer Streit um Dienstauftraege [09.12.2026, A13/A14]:
 * {@code streitfaelle} listet, {@code entscheiden <nr> nehmer|geber|teilen <prozent>
 * [vermerk]} entscheidet. Laut ortsmenues 3.10 bleibt das ein Befehl (kein Menue).
 *
 * <p>Die Rechtefrage steht an EINER Stelle ({@link #alsTeam}) vor dem Buch - jeder Zweig
 * geht hindurch.
 */
final class AuftragBefehle {

    /** Wer schlichten darf - das Team (plugin.yml, default op). */
    static final String RECHT = "freimarken.auftrag.schlichten";

    private final Supplier<Auftragsbuch> buch;
    private final Function<UUID, String> name;
    private final Sprache sprache;
    private final Logger protokoll;

    /**
     * @param buch das Auftragsbuch - beim Gebrauch gefragt (null: noch nicht gebaut)
     * @param name der Anzeigename je Kennung
     */
    AuftragBefehle(Supplier<Auftragsbuch> buch, Function<UUID, String> name, Sprache sprache,
                   Logger protokoll) {
        if (buch == null || name == null || sprache == null || protokoll == null) {
            throw new IllegalArgumentException("/auftrag braucht Buch, Namen, Sprache und"
                    + " Protokoll");
        }
        this.buch = buch;
        this.name = name;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    LiteralCommandNode<CommandSourceStack> auftrag() {
        // requires nur fuer Vorschlaege und Tafel 31eh - die massgebliche Frage ist alsTeam.
        return Commands.literal("auftrag")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, wer -> nutzung()))
                .then(Commands.literal("streitfaelle")
                        .executes(z -> antworte(z, wer -> streitfaelle())))
                .then(Commands.literal("entscheiden")
                        .executes(z -> antworte(z, wer -> nutzung()))
                        .then(Commands.argument("nr", LongArgumentType.longArg(1L))
                                .executes(z -> antworte(z, wer -> nutzung()))
                                .then(Commands.literal("nehmer")
                                        .executes(z -> entscheide(z, 100, ""))
                                        .then(Commands.argument("vermerk",
                                                        StringArgumentType.greedyString())
                                                .executes(z -> entscheide(z, 100,
                                                        StringArgumentType.getString(z,
                                                                "vermerk")))))
                                .then(Commands.literal("geber")
                                        .executes(z -> entscheide(z, 0, ""))
                                        .then(Commands.argument("vermerk",
                                                        StringArgumentType.greedyString())
                                                .executes(z -> entscheide(z, 0,
                                                        StringArgumentType.getString(z,
                                                                "vermerk")))))
                                .then(Commands.literal("teilen")
                                        .executes(z -> antworte(z, wer -> nutzung()))
                                        .then(Commands.argument("prozent",
                                                        IntegerArgumentType.integer(0, 100))
                                                .executes(z -> entscheide(z,
                                                        IntegerArgumentType.getInteger(z,
                                                                "prozent"), ""))
                                                .then(Commands.argument("vermerk",
                                                                StringArgumentType.greedyString())
                                                        .executes(z -> entscheide(z,
                                                                IntegerArgumentType.getInteger(
                                                                        z, "prozent"),
                                                                StringArgumentType.getString(z,
                                                                        "vermerk"))))))))
                .build();
    }

    private int entscheide(CommandContext<CommandSourceStack> z, int prozent, String vermerk) {
        long nr = LongArgumentType.getLong(z, "nr");
        return antworte(z, wer -> entscheide(wer, nr, prozent, vermerk));
    }

    /** Spieler oder Konsole (Kennung {@code null}) - die Antwort geht an den Sender. */
    private int antworte(CommandContext<CommandSourceStack> z,
                         Function<UUID, List<Component>> tat) {
        var sender = z.getSource().getSender();
        UUID wer = sender instanceof Player spieler ? spieler.getUniqueId() : null;
        alsTeam(sender::hasPermission, wer, tat).forEach(sender::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    /**
     * DIE Rechtefrage - die eine Stelle vor dem Buch. Ohne {@link #RECHT} kommt die Absage,
     * und das Buch wird nicht gefragt.
     */
    List<Component> alsTeam(Predicate<String> darf, UUID wer,
                            Function<UUID, List<Component>> tat) {
        if (!darf.test(RECHT)) {
            return sprache.bau(AuftragSatz.SCHLICHTEN_KEIN_RECHT, 1L, Einsatz.keine());
        }
        return tat.apply(wer);
    }

    List<Component> nutzung() {
        return sprache.bau(AuftragSatz.SCHLICHTEN_NUTZUNG, 1L, Einsatz.keine());
    }

    /** Die Streitfaelle, aelteste zuerst; je Fall eine Zeile mit dem Grund. */
    List<Component> streitfaelle() {
        Auftragsbuch b = buch.get();
        if (b == null) {
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
        try {
            List<Auftrag> faelle = b.streitfaelle();
            if (faelle.isEmpty()) {
                return sprache.bau(AuftragSatz.SCHLICHTEN_LEER, 1L, Einsatz.keine());
            }
            List<Component> zeilen = new ArrayList<>();
            for (Auftrag a : faelle) {
                zeilen.addAll(sprache.bau(AuftragSatz.SCHLICHTEN_FALL, 1L,
                        Einsatz.von("nr", a.id()).mit("geber", name.apply(a.geber()))
                                .mit("nehmer", name.apply(a.nehmer()))
                                .mit("betrag", sprache.betrag(a.rest()))
                                .mit("grund", b.vermerk(a.id()))));
            }
            return zeilen;
        } catch (RuntimeException fehler) {
            protokoll.warning("/auftrag streitfaelle gestoert - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
    }

    /** Ein Streit wird entschieden; {@code prozent} geht an den Nehmer. */
    List<Component> entscheide(UUID wer, long nr, int prozent, String vermerk) {
        Auftragsbuch b = buch.get();
        if (b == null) {
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
        Auftragsbuch.Ergebnis e;
        try {
            e = b.entscheide(wer, nr, prozent, vermerk);
        } catch (RuntimeException fehler) {
            protokoll.warning("/auftrag entscheiden " + nr + " von " + wer + " gestoert - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return sprache.bau(AuftragSatz.SCHLICHTEN_GESTOERT, 1L, Einsatz.keine());
        }
        return switch (e.bescheid()) {
            case GUT -> {
                protokoll.info("Auftrag " + nr + " entschieden von " + wer + ": " + prozent
                        + "% an den Nehmer - " + e.betrag() + " an den Nehmer, " + e.zahl()
                        + " an den Geber");
                yield sprache.bau(AuftragSatz.SCHLICHTEN_ENTSCHIEDEN, 1L,
                        Einsatz.von("nr", nr).mit("nehmer", sprache.betrag(e.betrag()))
                                .mit("geber", sprache.betrag(e.zahl())));
            }
            case UNGEWISS -> {
                protokoll.warning("Auftrag " + nr + ": Entscheid ungewiss (von " + wer
                        + ") - vielleicht gebucht");
                yield sprache.bau(AuftragSatz.UNGEWISS, 1L, Einsatz.keine());
            }
            case UNBEKANNT -> sprache.bau(AuftragSatz.UNBEKANNT, 1L, Einsatz.keine());
            case UNGUELTIG -> sprache.bau(AuftragSatz.SCHLICHTEN_UNGUELTIG, 1L,
                    Einsatz.keine());
            default -> sprache.bau(AuftragSatz.SCHLICHTEN_KEIN_STREIT, 1L, Einsatz.keine());
        };
    }
}
