package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Steuerbuch;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /steuer} und {@code /steuer zahlen} - die Grundsteuer [07.12.2026, B1].
 *
 * <p>{@code /steuer} zeigt den Besitz je Art mit Satz, die Schuld, die naechste Erhebung und
 * jede eigene Freistadt. {@code /steuer zahlen} begleicht die eigene Schuld aus dem Guthaben
 * und die der eigenen Staedte aus deren Kasse - beides in {@link Steuerbuch#begleiche}, in
 * einem Zug. Der Befehl rechnet nichts selbst.
 *
 * <p>EIN Recht am Baum: Jeder Zweig betrifft nur den, der tippt, und seine eigenen Staedte.
 */
final class SteuerBefehle {

    /** {@code /steuer} - fuer jeden. */
    static final String RECHT = "freimarken.steuer";

    /** Der Name des Befehls - er steht woertlich in den Saetzen der Sprachdatei. */
    static final String ARGUMENT = "steuer";

    static final String ZAHLEN = "zahlen";

    private final Steuerbuch buch;
    private final Sprache sprache;
    private final Logger protokoll;

    SteuerBefehle(Steuerbuch buch, Sprache sprache, Logger protokoll) {
        if (buch == null || sprache == null || protokoll == null) {
            throw new IllegalArgumentException("/steuer braucht Buch, Sprache und Protokoll");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /** Der Baum. */
    LiteralCommandNode<CommandSourceStack> steuer() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, () -> stand(z.getSource().getExecutor())))
                .then(Commands.literal(ZAHLEN)
                        .executes(z -> antworte(z, () -> zahlen(z.getSource().getExecutor()))))
                .build();
    }

    /** {@code /steuer}. */
    List<Component> stand(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.STEUER_KONSOLE, 1L, Einsatz.keine());
        }
        try {
            return standZeilen(sprache, buch.stand(spieler.getUniqueId()));
        } catch (RuntimeException fehler) {
            return stoerung("Stand", fehler);
        }
    }

    /** {@code /steuer zahlen}. */
    List<Component> zahlen(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.STEUER_KONSOLE, 1L, Einsatz.keine());
        }
        try {
            return zahlungZeilen(sprache, buch.begleiche(spieler.getUniqueId()));
        } catch (de.freimarken.kern.Zug.Ungewiss ungewiss) {
            // Vielleicht bezahlt - nie "Stoerung, nichts geschehen" [08.12.2026].
            protokoll.log(Level.WARNING, "Grundsteuer: Zahlung ungewiss", ungewiss);
            return sprache.bau(MarkSatz.UNGEWISS, 1L, Einsatz.keine());
        } catch (RuntimeException fehler) {
            return stoerung("Zahlung", fehler);
        }
    }

    private List<Component> stoerung(String was, RuntimeException fehler) {
        protokoll.log(Level.WARNING, "Grundsteuer: " + was + " gescheitert ("
                + fehler.getClass().getSimpleName() + ")", fehler);
        return sprache.bau(MarkSatz.STEUER_STOERUNG, 1L, Einsatz.keine());
    }

    // --- Die Naht: Zeilen ohne Player und ohne Bukkit ----------------------------------

    static List<Component> standZeilen(Sprache sprache, Steuerbuch.Stand stand) {
        List<Component> zeilen = new ArrayList<>(
                sprache.bau(MarkSatz.STEUER_KOPF, 1L, Einsatz.keine()));
        if (!stand.werte().an()) {
            zeilen.addAll(sprache.bau(MarkSatz.STEUER_ABGESCHALTET, 1L, Einsatz.keine()));
        } else if (stand.felder() == 0 && stand.inseln() == 0 && stand.wolken() == 0) {
            zeilen.addAll(sprache.bau(MarkSatz.STEUER_KEIN_BESITZ, 1L, Einsatz.keine()));
        } else {
            art(sprache, zeilen, MarkSatz.STEUER_FELDER, stand.felder(), stand.werte().feld(),
                    stand.satzFelder());
            art(sprache, zeilen, MarkSatz.STEUER_INSELN, stand.inseln(),
                    stand.werte().insel(), stand.satzInseln());
            art(sprache, zeilen, MarkSatz.STEUER_WOLKEN, stand.wolken(),
                    stand.werte().wolke(), stand.satzWolken());
            if (stand.satz() > 0L) {
                zeilen.addAll(sprache.bau(MarkSatz.STEUER_SUMME, 1L,
                        Einsatz.von("betrag", sprache.betrag(stand.satz())).mit("tag",
                                sprache.muster(MarkSatz.STEUER_TAG_MUSTER)
                                        .format(stand.faellig()))));
            } else {
                zeilen.addAll(sprache.bau(MarkSatz.STEUER_SUMME_NULL, 1L, Einsatz.keine()));
            }
        }
        if (stand.schuld() > 0L) {
            zeilen.addAll(sprache.bau(MarkSatz.STEUER_SCHULD, 1L,
                    Einsatz.von("schuld", sprache.betrag(stand.schuld()))));
        } else {
            zeilen.addAll(sprache.bau(MarkSatz.STEUER_SCHULDFREI, 1L, Einsatz.keine()));
        }
        for (Steuerbuch.Stadtstand stadt : stand.staedte()) {
            Einsatz werte = Einsatz.von("stadt", stadt.stadt().name())
                    .mit("zellen", stadt.zellen())
                    .mit("betrag", sprache.betrag(stadt.satz()));
            if (stadt.schuld() > 0L) {
                zeilen.addAll(sprache.bau(MarkSatz.STEUER_STADT_SCHULD, 1L,
                        werte.mit("schuld", sprache.betrag(stadt.schuld()))));
            } else {
                zeilen.addAll(sprache.bau(MarkSatz.STEUER_STADT, 1L, werte));
            }
        }
        return zeilen;
    }

    /** Eine Zeile je Art - nur fuer eine Art, die der Spieler besitzt. */
    private static void art(Sprache sprache, List<Component> zeilen, MarkSatz satz, int anzahl,
                            long jeStueck, long zusammen) {
        if (anzahl <= 0) {
            return;
        }
        zeilen.addAll(sprache.bau(satz, 1L, Einsatz.von("anzahl", anzahl)
                .mit("satz", sprache.betrag(jeStueck))
                .mit("betrag", sprache.betrag(zusammen))));
    }

    static List<Component> zahlungZeilen(Sprache sprache, Steuerbuch.Begleichung b) {
        if (b.nichtsOffen()) {
            return sprache.bau(MarkSatz.STEUER_ZAHLEN_NICHTS, 1L, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>();
        Steuerbuch.Zahlung eigene = b.eigene();
        if (eigene.rest() == 0L && eigene.gezahlt() > 0L) {
            zeilen.addAll(sprache.bau(MarkSatz.STEUER_ZAHLEN_BEZAHLT, 1L,
                    Einsatz.von("betrag", sprache.betrag(eigene.gezahlt()))));
        } else if (eigene.rest() > 0L && eigene.gezahlt() > 0L) {
            zeilen.addAll(sprache.bau(MarkSatz.STEUER_ZAHLEN_REST, 1L,
                    Einsatz.von("betrag", sprache.betrag(eigene.gezahlt()))
                            .mit("rest", sprache.betrag(eigene.rest()))));
        } else if (eigene.rest() > 0L) {
            zeilen.addAll(sprache.bau(MarkSatz.STEUER_ZAHLEN_LEER, 1L,
                    Einsatz.von("rest", sprache.betrag(eigene.rest()))));
        }
        for (Steuerbuch.Stadtzahlung stadt : b.staedte()) {
            Einsatz name = Einsatz.von("stadt", stadt.stadt().name());
            if (stadt.rest() == 0L) {
                zeilen.addAll(sprache.bau(MarkSatz.STEUER_ZAHLEN_STADT_BEZAHLT, 1L,
                        name.mit("betrag", sprache.betrag(stadt.gezahlt()))));
            } else if (stadt.gezahlt() > 0L) {
                zeilen.addAll(sprache.bau(MarkSatz.STEUER_ZAHLEN_STADT_REST, 1L,
                        name.mit("betrag", sprache.betrag(stadt.gezahlt()))
                                .mit("rest", sprache.betrag(stadt.rest()))));
            } else {
                zeilen.addAll(sprache.bau(MarkSatz.STEUER_ZAHLEN_STADT_LEER, 1L,
                        name.mit("rest", sprache.betrag(stadt.rest()))));
            }
        }
        return zeilen;
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
