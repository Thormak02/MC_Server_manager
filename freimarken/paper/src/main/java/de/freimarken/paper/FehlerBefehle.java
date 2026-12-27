package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Fehlerbericht;
import de.freimarken.kern.Fehlerbuch;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /bugreport <text>} [27.12.2026]: einen Fehler im Spiel melden. Ohne Text zeigt der
 * Befehl, wie es geht, und die eigenen Berichte mit ihrem Stand. Bearbeitet wird im Manager
 * (Seite Fehlerberichte); die Antwort bringt {@link Fehlerbote}.
 */
final class FehlerBefehle {

    /** Wer Fehler melden darf - jeder ({@code default: true}). */
    static final String RECHT = "freimarken.bugreport";

    static final String ARGUMENT = "bugreport";

    private final Fehlerbuch buch;
    private final Sprache sprache;
    private final MeldeBefehle.Ortsgeber orte;
    /** Was das Plugin selbst dazuschreibt: Fassung, Spielmodus, Gegenstand in der Hand. */
    private final Function<Player, String> umgebung;
    private final MeldeBefehle.Ansagekreis kreis;
    private final MeldeBefehle.Uhr uhr;
    private final Logger protokoll;

    FehlerBefehle(Fehlerbuch buch, Sprache sprache, MeldeBefehle.Ortsgeber orte,
                  Function<Player, String> umgebung, MeldeBefehle.Ansagekreis kreis,
                  MeldeBefehle.Uhr uhr, Logger protokoll) {
        if (buch == null || sprache == null || orte == null || umgebung == null
                || kreis == null || uhr == null || protokoll == null) {
            throw new IllegalArgumentException("/bugreport braucht alle Teile");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.orte = orte;
        this.umgebung = umgebung;
        this.kreis = kreis;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    LiteralCommandNode<CommandSourceStack> bugreport() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(this::zeige)
                .then(Commands.argument("text", StringArgumentType.greedyString())
                        .executes(this::melde))
                .build();
    }

    /** Ohne Text: wie es geht, darunter die eigenen Berichte. */
    private int zeige(CommandContext<CommandSourceStack> z) {
        Audience an = z.getSource().getSender();
        List<Component> zeilen = new ArrayList<>(
                sprache.bau(FehlerSatz.HILFE, 1L, Einsatz.keine()));
        if (an instanceof Player wer) {
            try {
                List<Fehlerbericht> eigene = buch.eigene(wer.getUniqueId());
                if (!eigene.isEmpty()) {
                    zeilen.addAll(sprache.bau(FehlerSatz.LISTE_KOPF, 1L, Einsatz.keine()));
                }
                for (Fehlerbericht einer : eigene) {
                    zeilen.addAll(sprache.bau(FehlerSatz.LISTE_ZEILE, 1L,
                            Einsatz.von("nummer", einer.nummer())
                                    .mit("stand", sprache.wort(
                                            FehlerSatz.standwort(einer.stand()),
                                            Einsatz.keine()))
                                    .mit("text", kurz(einer.text()))));
                }
            } catch (IllegalStateException gestoert) {
                protokoll.warning("Die Fehlerberichte von " + wer.getName()
                        + " sind nicht lesbar: " + gestoert.getMessage());
                zeilen = new ArrayList<>(
                        sprache.bau(FehlerSatz.GESTOERT, 1L, Einsatz.keine()));
            }
        }
        sende(an, zeilen);
        return Command.SINGLE_SUCCESS;
    }

    private int melde(CommandContext<CommandSourceStack> z) {
        if (!(z.getSource().getSender() instanceof Player wer)) {
            sende(z.getSource().getSender(),
                    sprache.bau(FehlerSatz.NUR_SPIELER, 1L, Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        String text = StringArgumentType.getString(z, "text");
        MeldeBefehle.Ort ort = orte.ortVon(wer);
        Fehlerbuch.Entscheid entscheid = buch.melde(wer.getUniqueId(), text, ort.welt(),
                ort.x(), ort.y(), ort.z(), umgebung.apply(wer), uhr.jetzt());
        sende(wer, antwort(entscheid));
        if (entscheid.bescheid() == Fehlerbuch.Bescheid.ANGELEGT) {
            Fehlerbericht neu = entscheid.bericht();
            protokoll.info("Fehlerbericht " + neu.nummer() + " von " + wer.getName() + ": "
                    + neu.text());
            sageAn(neu, wer.getName());
        }
        return Command.SINGLE_SUCCESS;
    }

    private List<Component> antwort(Fehlerbuch.Entscheid entscheid) {
        return switch (entscheid.bescheid()) {
            case ANGELEGT -> sprache.bau(FehlerSatz.ANGELEGT, 1L,
                    Einsatz.von("nummer", entscheid.bericht().nummer()));
            case TEXT_UNBRAUCHBAR -> sprache.bau(FehlerSatz.TEXT_UNBRAUCHBAR, 1L,
                    Einsatz.von("mindestens", Fehlerbericht.KUERZESTER_TEXT)
                            .mit("hoechstens", Fehlerbericht.LAENGSTER_TEXT));
            case ABKLINGZEIT -> sprache.bau(FehlerSatz.ABKLINGZEIT, entscheid.zahl(),
                    Einsatz.von("sekunden", entscheid.zahl()));
            case ZU_VIELE_OFFENE -> sprache.bau(FehlerSatz.ZU_VIELE_OFFENE, entscheid.zahl(),
                    Einsatz.von("grenze", entscheid.zahl()));
            case GESTOERT -> sprache.bau(FehlerSatz.GESTOERT, 1L, Einsatz.keine());
        };
    }

    private void sageAn(Fehlerbericht neu, String melder) {
        if (sprache.leerGelassen(FehlerSatz.ANSAGE)) {
            return;
        }
        List<Component> zeilen = sprache.bau(FehlerSatz.ANSAGE, 1L,
                Einsatz.von("nummer", neu.nummer()).mit("melder", melder)
                        .mit("text", neu.text()));
        for (Audience einer : kreis.moderatoren()) {
            sende(einer, zeilen);
        }
    }

    /** Fuer die Liste: hoechstens 60 Zeichen, kein halbiertes Zeichenpaar. */
    private static String kurz(String text) {
        return text.codePointCount(0, text.length()) <= 60 ? text
                : text.substring(0, text.offsetByCodePoints(0, 57)) + "...";
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Audience an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }
}
