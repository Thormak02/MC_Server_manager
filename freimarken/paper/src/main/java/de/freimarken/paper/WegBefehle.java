package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Wegziel;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /weg} - die Spur zu einem Portal oder Ort in Altfurt [06.12.2026].
 *
 * <p>{@code /weg} listet die Ziele, {@code /weg <ziel>} zeigt dem Tippenden die Spur,
 * {@code /weg aus} beendet sie. Jeder Zweig betrifft nur den, der tippt - ein Recht
 * ({@link #RECHT}, default true) fuer alles. Jedes Literal hat sein eigenes
 * {@code executes}. Ein Ziel namens "aus" gaelte als das Literal - {@link Wegziel} lehnt
 * den Schluessel darum ab.
 */
final class WegBefehle {

    /** {@code /weg} - fuer jeden. */
    static final String RECHT = "freimarken.weg";

    /** Der Name des Befehls - er steht woertlich in den Saetzen der Sprachdatei. */
    static final String ARGUMENT = "weg";

    static final String AUS = "aus";

    private final Wegfuehrung fuehrung;
    private final Sprache sprache;

    WegBefehle(Wegfuehrung fuehrung, Sprache sprache) {
        if (fuehrung == null || sprache == null) {
            throw new IllegalArgumentException("/weg braucht Fuehrung und Sprache");
        }
        this.fuehrung = fuehrung;
        this.sprache = sprache;
    }

    /** Der Baum. */
    LiteralCommandNode<CommandSourceStack> weg() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                .then(Commands.literal(AUS)
                        .executes(z -> antworte(z, () -> aus(z.getSource().getExecutor()))))
                .then(Commands.argument("ziel", StringArgumentType.word())
                        .suggests((z, bauer) -> {
                            String getippt = bauer.getRemaining().toLowerCase(Locale.ROOT);
                            for (Wegziel ziel : fuehrung.ziele()) {
                                if (ziel.schluessel().startsWith(getippt)) {
                                    bauer.suggest(ziel.schluessel());
                                }
                            }
                            if (AUS.startsWith(getippt)) {
                                bauer.suggest(AUS);
                            }
                            return bauer.buildFuture();
                        })
                        .executes(z -> antworte(z, () -> ziel(z.getSource().getExecutor(),
                                StringArgumentType.getString(z, "ziel")))))
                .build();
    }

    /** {@code /weg} - die Ziele, Portale und Orte, mit ihrem Schluessel zum Tippen. */
    List<Component> liste(Entity wer) {
        if (!(wer instanceof Player)) {
            return satz(WegSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        if (!fuehrung.gibtEs()) {
            return satz(WegSatz.KEINE, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>(satz(WegSatz.LISTE_KOPF, Einsatz.keine()));
        for (Wegziel ziel : fuehrung.ziele()) {
            zeilen.addAll(satz(WegSatz.LISTE_ZEILE, Einsatz.von("schluessel",
                    ziel.schluessel()).mit("ziel", ziel.name())));
        }
        zeilen.addAll(satz(WegSatz.LISTE_FUSS, Einsatz.keine()));
        return zeilen;
    }

    /** {@code /weg aus}. */
    List<Component> aus(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(WegSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        return fuehrung.beende(spieler) ? satz(WegSatz.AUS, Einsatz.keine())
                : satz(WegSatz.NICHTS_LAUFEND, Einsatz.keine());
    }

    /** {@code /weg <ziel>}. */
    List<Component> ziel(Entity wer, String eingabe) {
        if (!(wer instanceof Player spieler)) {
            return satz(WegSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        if (AUS.equalsIgnoreCase(eingabe)) {
            return aus(spieler);
        }
        Wegfuehrung.Start start = fuehrung.starte(spieler, eingabe);
        return switch (start) {
            case KEINE -> satz(WegSatz.KEINE, Einsatz.keine());
            case UNBEKANNT -> satz(WegSatz.UNBEKANNT, Einsatz.von("eingabe", eingabe));
            case ANDERE_WELT -> satz(WegSatz.ANDERE_WELT, Einsatz.keine());
            case SCHON_DA -> satz(WegSatz.SCHON_DA, Einsatz.von("ziel",
                    fuehrung.ziel(eingabe).name()));
            case LOS -> satz(WegSatz.LOS, Einsatz.von("ziel", fuehrung.ziel(eingabe).name()));
        };
    }

    private List<Component> satz(WegSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
