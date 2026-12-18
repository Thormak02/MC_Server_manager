package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import de.freimarken.kern.Chronikablage;
import de.freimarken.kern.Chronikart;
import de.freimarken.kern.Chronikbuch;
import de.freimarken.kern.Chronikzeile;
import de.freimarken.kern.Seitenregel;
import de.freimarken.kern.Wirtschaftsstand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;

/** {@code /freimarken chronik} - was die Spielerseite zeigt, und wie eine Zeile verschwindet. */
final class ChronikBefehle {

    private final Chronikablage ablage;
    private final Wirtschaftsstand wirtschaft;
    private final Sprache sprache;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;

    ChronikBefehle(Chronikablage ablage, Wirtschaftsstand wirtschaft, Sprache sprache,
                   Blocktext.Namensgeber namen, Logger protokoll) {
        this.ablage = ablage;
        this.wirtschaft = wirtschaft;
        this.sprache = sprache;
        this.namen = namen;
        this.protokoll = protokoll;
    }

    /** Der Zweig fuer {@link BundBefehle}. */
    LiteralArgumentBuilder<CommandSourceStack> chronik() {
        return Commands.literal("chronik")
                .requires(quelle -> quelle.getSender()
                        .hasPermission(BundBefehle.RECHT_VERWALTEN))
                .executes(z -> zeige(z, 1))
                .then(Commands.argument("seite", IntegerArgumentType.integer(1))
                        .executes(z -> zeige(z, IntegerArgumentType.getInteger(z, "seite"))))
                .then(Commands.literal("entfernen")
                        .executes(z -> zeige(z, 1))
                        .then(Commands.argument("nummer", LongArgumentType.longArg(1L))
                                .executes(this::entferne)));
    }

    /** Hinter der letzten Seite kommt noch einmal die letzte. */
    private int zeige(CommandContext<CommandSourceStack> z, int gewuenscht) {
        return antworte(z, () -> {
            List<Chronikzeile> alle = new Chronikbuch(ablage.alle()).sichtbare();
            if (alle.isEmpty()) {
                return satz(ChronikSatz.LEER, Einsatz.keine());
            }
            int jeSeite = wirtschaft.werte().kalender().zeilen();
            int seiten = Seitenregel.seiten(alle.size(), jeSeite);
            int seite = Math.min(gewuenscht, seiten);
            List<Chronikzeile> diese = alle.subList(
                    Seitenregel.ersteZeile(seite, alle.size(), jeSeite),
                    Seitenregel.letzteZeile(seite, alle.size(), jeSeite));
            List<Component> zeilen = new ArrayList<>(satz(ChronikSatz.KOPF,
                    Einsatz.von("seite", seite).mit("seiten", seiten)));
            diese.forEach(zeile -> zeilen.addAll(satz(ChronikSatz.ZEILE, werte(zeile))));
            zeilen.addAll(satz(ChronikSatz.FUSS, nummerwert(diese.getFirst().nummer())));
            return zeilen;
        });
    }

    private int entferne(CommandContext<CommandSourceStack> z) {
        long nummer = LongArgumentType.getLong(z, "nummer");
        return antworte(z, () -> {
            if (!ablage.verbirg(nummer)) {
                return satz(ChronikSatz.UNBEKANNT, nummerwert(nummer));
            }
            protokoll.info(z.getSource().getSender().getName() + " hat Zeile " + nummer
                    + " der Chronik entfernt.");
            return satz(ChronikSatz.ENTFERNT, nummerwert(nummer));
        });
    }

    private Einsatz werte(Chronikzeile zeile) {
        Einsatz zeit = nummerwert(zeile.nummer())
                .mit("zeit", sprache.muster(ChronikSatz.ZEIT_MUSTER).format(
                        zeile.am().atZone(wirtschaft.werte().zeit().zone())));
        if (zeile.art() == Chronikart.GEGNER_SIEG) {
            // [Y47] Der Gegner steht im Wort, der Bezwinger als Name - nie der Gegner als
            // Name, auch ohne Kennung nicht.
            return zeit.mit("art", sprache.wort(ChronikSatz.GEGNER_SIEG,
                            Einsatz.von("gegner", zeile.name())))
                    .mit("name", zeile.spieler() == null ? "" : namen.von(zeile.spieler()));
        }
        return zeit.mit("art", sprache.wort(wort(zeile.art()), Einsatz.keine()))
                .mit("name", zeile.spieler() == null ? zeile.name()
                        : namen.von(zeile.spieler()));
    }

    private static ChronikSatz wort(Chronikart art) {
        return switch (art) {
            case STADT_GEGRUENDET -> ChronikSatz.STADT_GEGRUENDET;
            case STADT_AUFGELOEST -> ChronikSatz.STADT_AUFGELOEST;
            case TERMIN -> ChronikSatz.TERMIN;
            case ANGELSIEGER -> ChronikSatz.ANGELSIEGER;
            case ANGELREKORD -> ChronikSatz.ANGELREKORD;
            case INSELSPITZE -> ChronikSatz.INSELSPITZE;
            case GEGNER_SIEG -> ChronikSatz.GEGNER_SIEG;
            case ERSTBEZWINGUNG -> ChronikSatz.ERSTBEZWINGUNG; // [R50 B50]
        };
    }

    /** Als Text: In einen Befehl gehoert 1234 und nicht 1.234. */
    private static Einsatz nummerwert(long nummer) {
        return Einsatz.von("nummer", Long.toString(nummer));
    }

    private List<Component> satz(ChronikSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    private int antworte(CommandContext<CommandSourceStack> z, Supplier<List<Component>> was) {
        List<Component> zeilen;
        try {
            zeilen = was.get();
        } catch (RuntimeException gestoert) {
            protokoll.log(Level.WARNING, "Die Chronik antwortet nicht: "
                    + gestoert.getClass().getSimpleName(), gestoert);
            zeilen = satz(ChronikSatz.GESTOERT, Einsatz.keine());
        }
        zeilen.forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
