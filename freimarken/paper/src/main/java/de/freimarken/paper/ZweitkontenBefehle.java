package de.freimarken.paper;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Adressablage;
import de.freimarken.kern.Zweitkontenwerte;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;

/**
 * {@code /zweitkonten SPIELER} [D40] - welche Konten sich in der Aufbewahrungsfrist eine
 * Adresse mit diesem teilen. Nur das Team ({@link Zweitkontenwache#RECHT}). Ein Hinweis,
 * kein Beweis: Familie, WG und Schule teilen sich Adressen.
 */
final class ZweitkontenBefehle {

    private static final String SPIELER = "spieler";

    private final Supplier<Adressablage> ablage;
    private final Supplier<Zweitkontenwerte> werte;
    private final Sprache sprache;
    private final Function<String, UUID> kennung;
    private final Function<UUID, String> namen;
    private final Supplier<ZoneId> zone;
    private final Logger protokoll;

    ZweitkontenBefehle(Supplier<Adressablage> ablage, Supplier<Zweitkontenwerte> werte,
                       Sprache sprache, Function<String, UUID> kennung,
                       Function<UUID, String> namen, Supplier<ZoneId> zone, Logger protokoll) {
        if (ablage == null || werte == null || sprache == null || kennung == null
                || namen == null || zone == null || protokoll == null) {
            throw new IllegalArgumentException("/zweitkonten braucht alle Teile");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.sprache = sprache;
        this.kennung = kennung;
        this.namen = namen;
        this.zone = zone;
        this.protokoll = protokoll;
    }

    LiteralCommandNode<CommandSourceStack> zweitkonten() {
        return Commands.literal("zweitkonten")
                .requires(quelle -> quelle.getSender().hasPermission(Zweitkontenwache.RECHT))
                .then(Commands.argument(SPIELER, StringArgumentType.word())
                        .executes(this::zeige))
                .build();
    }

    private int zeige(CommandContext<CommandSourceStack> z) {
        CommandSender an = z.getSource().getSender();
        sende(an, zeilen(StringArgumentType.getString(z, SPIELER)));
        return 1;
    }

    /** Die Antwort auf {@code /zweitkonten NAME} - ohne Ereignis pruefbar. */
    List<Component> zeilen(String name) {
        if (!werte.get().an()) {
            return sprache.bau(SchutzSatz.ZWEITKONTO_AUS, 1L, Einsatz.keine());
        }
        UUID wer = kennung.apply(name);
        if (wer == null) {
            return sprache.bau(SchutzSatz.ZWEITKONTO_UNBEKANNT, 1L,
                    Einsatz.von("spieler", name));
        }
        List<Adressablage.Eintrag> andere;
        try {
            andere = ablage.get().teilen(wer);
        } catch (RuntimeException fehler) {
            protokoll.warning("/zweitkonten " + name + ": " + fehler.getClass().getSimpleName()
                    + ": " + fehler.getMessage());
            return sprache.bau(SchutzSatz.ZWEITKONTO_GESTOERT, 1L, Einsatz.keine());
        }
        if (andere.isEmpty()) {
            return sprache.bau(SchutzSatz.ZWEITKONTO_KEINE, 1L, Einsatz.von("spieler", name));
        }
        DateTimeFormatter muster = sprache.muster(SchutzSatz.ZWEITKONTO_DATUM)
                .withZone(zone.get());
        List<Component> zeilen = new ArrayList<>(sprache.bau(SchutzSatz.ZWEITKONTO_KOPF, 1L,
                Einsatz.von("spieler", name)));
        for (Adressablage.Eintrag e : andere) {
            zeilen.addAll(sprache.bau(SchutzSatz.ZWEITKONTO_ZEILE, 1L,
                    Einsatz.von("name", namen.apply(e.spieler()))
                            .mit("zuletzt", muster.format(e.zuletzt()))));
        }
        return List.copyOf(zeilen);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(CommandSender an, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            an.sendMessage(zeile);
        }
    }
}
