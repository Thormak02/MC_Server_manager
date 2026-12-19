package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/**
 * {@code /frage <text>} und {@code /frage ok} [19.12.2026, R56 Bahn J56, Entwurf 2.2] - die
 * Auskunft im Chat. Die Regeln stehen in {@link Kiauskunft}; hier steht nur der Baum.
 *
 * <p><b>EIN Textargument und kein Literal {@code ok}</b>: Ein Literal neben dem Text
 * verdeckte jede Frage, die mit "ok" beginnt. Ob der Text genau "ok" ist, entscheidet
 * {@link Kiauskunft#stelle}.
 */
final class KiFrageBefehle {

    /** Der Name des Befehls. */
    static final String NAME = "frage";

    /** Wer fragen darf. Vorgabe: jeder - die Grenzen stehen in {@code ki_assistent:}. */
    static final String RECHT = "freimarken.frage";

    /** Der Name des Textarguments. */
    static final String TEXT = "text";

    private final Supplier<Kiauskunft> auskunft;
    private final Sprache sprache;

    /**
     * @param auskunft die Auskunft - beim Gebrauch gefragt; {@code null} heisst geschlossen
     */
    KiFrageBefehle(Supplier<Kiauskunft> auskunft, Sprache sprache) {
        this.auskunft = auskunft;
        this.sprache = sprache;
    }

    LiteralCommandNode<CommandSourceStack> frage() {
        return Commands.literal(NAME)
                .requires(q -> q.getExecutor() instanceof Player
                        && q.getSender().hasPermission(RECHT))
                .executes(z -> {
                    benutzung(z.getSource().getExecutor());
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.argument(TEXT, StringArgumentType.greedyString())
                        .executes(z -> {
                            stelle(z.getSource().getExecutor(),
                                    StringArgumentType.getString(z, TEXT));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    private void benutzung(Object wer) {
        if (!(wer instanceof Player p)) {
            return;
        }
        Kiauskunft a = auskunft.get();
        if (a == null) {
            geschlossen(p);
            return;
        }
        a.benutzung(p);
    }

    private void stelle(Object wer, String text) {
        if (!(wer instanceof Player p)) {
            return;
        }
        Kiauskunft a = auskunft.get();
        if (a == null) {
            geschlossen(p);
            return;
        }
        try {
            a.stelle(p, text);
        } catch (RuntimeException | LinkageError fehler) {
            // Ein Wurf aus dem Befehl schriebe Paper als "Command exception: /frage <Text>"
            // ins Protokoll - ohne die Marke, an der Befehlszeile.schwaerze den Text nimmt.
            // Darum hier gefangen (Muster GutscheinBefehle.loeseEin): nur der Typ ins
            // Protokoll, der Spieler bekommt den Satz der Stoerung.
            STOERUNGEN.warning("Auskunft: /frage gescheitert ("
                    + fehler.getClass().getSimpleName() + ").");
            sende(p, KiSatz.FEST_STOERUNG);
        }
    }

    /** Fuer den Fall oben - ohne Plugin-Protokoll, das diese Klasse nicht kennt. */
    private static final java.util.logging.Logger STOERUNGEN =
            java.util.logging.Logger.getLogger("Freimarken");

    /** Ohne Auskunft (nicht eingerichtet): der Satz "geschlossen". */
    private void geschlossen(Player p) {
        sende(p, KiSatz.GESCHLOSSEN);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private void sende(Player p, KiSatz satz) {
        sprache.bau(satz, 1L, Einsatz.keine()).forEach(p::sendMessage);
    }
}
