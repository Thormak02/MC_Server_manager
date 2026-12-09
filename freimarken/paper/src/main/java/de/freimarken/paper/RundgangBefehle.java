package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsstation;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /rundgang} - wie weit man ist und wohin es geht, die Spur aus und an, und eine
 * neue Runde von vorn [05.12.2026].
 *
 * <p><b>Ein Recht fuer alles</b> ({@link #RECHT}, default true): Jeder Zweig betrifft nur
 * den, der tippt. {@code neu} nimmt nichts zurueck - was gesehen ist, bleibt fuer den Rang
 * gezaehlt ({@link Rundgangsfuehrung}).
 *
 * <p><b>Jedes Literal hat sein eigenes {@code executes}</b>, auch wenn kein Argument
 * daneben steht - so bleibt Brigadiers englisches "Unknown or incomplete command" fern,
 * wenn spaeter eines dazukommt.
 */
final class RundgangBefehle {

    /** {@code /rundgang} - fuer jeden. */
    static final String RECHT = "freimarken.rundgang";

    /** Der Name des Befehls - er steht woertlich in den Saetzen der Sprachdatei. */
    static final String ARGUMENT = "rundgang";

    static final String AUS = "aus";

    static final String AN = "an";

    static final String NEU = "neu";

    private final Rundgang rundgang;
    private final Rundgangsfuehrung fuehrung;
    private final Sprache sprache;
    private final Logger protokoll;

    RundgangBefehle(Rundgang rundgang, Rundgangsfuehrung fuehrung, Sprache sprache,
                    Logger protokoll) {
        if (rundgang == null || fuehrung == null || sprache == null || protokoll == null) {
            throw new IllegalArgumentException("/rundgang braucht Rundgang, Fuehrung,"
                    + " Sprache und Protokoll");
        }
        this.rundgang = rundgang;
        this.fuehrung = fuehrung;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /** Der Baum. */
    LiteralCommandNode<CommandSourceStack> rundgang() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                // Gelesen wird der Stand des AUSFUEHRENDEN, gesendet an den, der getippt
                // hat - wie bei /funde.
                .executes(z -> antworte(z, () -> stand(z.getSource().getExecutor())))
                .then(Commands.literal(AUS)
                        .executes(z -> antworte(z,
                                () -> schalte(z.getSource().getExecutor(), false))))
                .then(Commands.literal(AN)
                        .executes(z -> antworte(z,
                                () -> schalte(z.getSource().getExecutor(), true))))
                .then(Commands.literal(NEU)
                        .executes(z -> antworte(z, () -> neu(z.getSource().getExecutor()))))
                .build();
    }

    /** Der Stand - wie weit, wohin, und ob die Spur an ist. */
    List<Component> stand(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(RundgangSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        if (!rundgang.gibtEs()) {
            return satz(RundgangSatz.KEINER, Einsatz.keine());
        }
        try {
            List<Component> zeilen = new ArrayList<>(satz(RundgangSatz.STAND_KOPF,
                    Einsatz.von("gesehen", fuehrung.erledigt(spieler))
                            .mit("alle", rundgang.stationen())));
            Rundgangsstation ziel = fuehrung.naechste(spieler);
            if (ziel == null) {
                // Den Hinweis auf /rundgang neu nur mit laufender Spur - sonst antwortete neu
                // "laeuft gerade nicht". Selbst ausgeschaltet gilt er: neu schaltet sie an.
                zeilen.addAll(satz(fuehrung.laeuft() ? RundgangSatz.STAND_FERTIG
                        : RundgangSatz.STAND_FERTIG_OHNE_SPUR, Einsatz.keine()));
                return zeilen;
            }
            zeilen.addAll(satz(RundgangSatz.STAND_ZIEL, Einsatz.von("station",
                            fuehrung.stationsname(ziel))
                    .mit("nummer", rundgang.verzeichnis().nummer(ziel.schluessel()))
                    .mit("alle", rundgang.stationen())));
            if (!fuehrung.laeuft()) {
                // Die Spur ist auf dem Server abgeschaltet - dann gibt es zu ihr nichts zu
                // sagen, und ein "Folge der Spur" waere eine Zusage ohne Spur.
                return zeilen;
            }
            if (fuehrung.istAus(spieler)) {
                zeilen.addAll(satz(RundgangSatz.STAND_AUS, Einsatz.keine()));
                return zeilen;
            }
            OptionalInt rest = fuehrung.restweg(spieler);
            zeilen.addAll(rest.isPresent()
                    ? satz(RundgangSatz.STAND_SPUR, Einsatz.von("rest", rest.getAsInt()))
                    : satz(RundgangSatz.STAND_ANDERSWO, Einsatz.keine()));
            return zeilen;
        } catch (RuntimeException fehler) {
            return gestoert(spieler, fehler);
        }
    }

    /** {@code /rundgang aus} und {@code an}. */
    List<Component> schalte(Entity wer, boolean an) {
        if (!(wer instanceof Player spieler)) {
            return satz(RundgangSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        if (!rundgang.gibtEs()) {
            return satz(RundgangSatz.KEINER, Einsatz.keine());
        }
        if (!fuehrung.laeuft()) {
            return satz(RundgangSatz.ABGESCHALTET, Einsatz.keine());
        }
        try {
            fuehrung.schalte(spieler, an);
            if (!an) {
                return satz(RundgangSatz.AUS, Einsatz.keine());
            }
            List<Component> zeilen = new ArrayList<>(satz(RundgangSatz.AN, Einsatz.keine()));
            if (fuehrung.naechste(spieler) == null) {
                // An, aber nichts zu fuehren - sonst wartete er auf eine Spur, die nie kommt.
                zeilen.addAll(satz(RundgangSatz.STAND_FERTIG, Einsatz.keine()));
            }
            return zeilen;
        } catch (RuntimeException fehler) {
            return gestoert(spieler, fehler);
        }
    }

    /** {@code /rundgang neu} - eine neue Runde, die Spur zeigt zur ersten Station. */
    List<Component> neu(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(RundgangSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        if (!rundgang.gibtEs()) {
            return satz(RundgangSatz.KEINER, Einsatz.keine());
        }
        if (!fuehrung.laeuft()) {
            // Wie bei aus und an: Ohne laufende Spur versprache der NEU-Satz eine.
            return satz(RundgangSatz.ABGESCHALTET, Einsatz.keine());
        }
        try {
            Rundgangsstation erste = fuehrung.neu(spieler);
            protokoll.info(spieler.getName() + " geht den Rundgang noch einmal von vorn.");
            return satz(RundgangSatz.NEU, Einsatz.von("station",
                    fuehrung.stationsname(erste)));
        } catch (RuntimeException fehler) {
            return gestoert(spieler, fehler);
        }
    }

    private List<Component> gestoert(Player spieler, RuntimeException fehler) {
        protokoll.log(Level.WARNING, "Rundgang nicht lesbar fuer " + spieler.getName() + ": "
                + fehler.getClass().getSimpleName(), fehler);
        return satz(RundgangSatz.NICHT_LESBAR, Einsatz.keine());
    }

    private List<Component> satz(RundgangSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
