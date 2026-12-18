package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/**
 * {@code /ueberfall} [R49b G49b] - der Rueckfall zur Seite "Ueberfaelle" beim Jaeger im
 * Forsttor (Figur mit {@code menue: lockmittel}): dieselben Angaben im Chat - wo Ueberfaelle
 * erlaubt sind, ob die persoenliche Beute bereit ist, die Regeln und der eigene
 * Dorfretter-Stand. Nur lesen; ein Ueberfall beginnt mit der Unheilvollen Flasche. Die Rechnung
 * steht in {@link Ueberfallseite#imChat} (eine Quelle fuer Seite und Befehl).
 */
final class UeberfallBefehle {

    /** Wer die Seite im Chat sehen darf. Vorgabe: jeder. */
    static final String RECHT = "freimarken.ueberfall";

    private final Supplier<Ueberfallseite> seite;
    private final Sprache sprache;

    UeberfallBefehle(Supplier<Ueberfallseite> seite, Sprache sprache) {
        this.seite = seite;
        this.sprache = sprache;
    }

    LiteralCommandNode<CommandSourceStack> ueberfall() {
        return Commands.literal("ueberfall")
                .requires(q -> q.getExecutor() instanceof Player
                        && q.getSender().hasPermission(RECHT))
                .executes(z -> {
                    zeige(z.getSource().getExecutor());
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    /** Die Seite im Chat; ohne Ueberfallwache der Satz "Ueberfaelle sind auf diesem Server aus". */
    void zeige(Object wer) {
        if (!(wer instanceof Player p)) {
            return;
        }
        Ueberfallseite s = seite.get();
        if (s == null) {
            sende(p, UeberfallSatz.CHAT_AUS, Einsatz.keine());
            return;
        }
        s.imChat(p.getUniqueId(), (satz, einsatz) -> sende(p, satz, einsatz));
    }

    private void sende(Player p, Satz satz, Einsatz einsatz) {
        sprache.bau(satz, 1L, einsatz).forEach(p::sendMessage);
    }
}
