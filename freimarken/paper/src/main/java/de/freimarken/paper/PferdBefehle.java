package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import de.freimarken.kern.Pferdestand;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /pferd rufen|heim} [09.12.2026, C8, Teil 7 D5] - das eigene Pferd herbeirufen und
 * heimschicken. Alle Pruefungen und die Buchung stehen in {@link Begleiterwache#rufe};
 * dieser Befehl waehlt nur den Satz. Ohne Zusatz: eine Zeile mit beiden.
 */
final class PferdBefehle {

    /** Wer rufen darf - dasselbe Recht wie der Stallmeister. Vorgabe: jeder. */
    static final String RECHT = "freimarken.pferd";

    private final Begleiterwache wache;
    private final Supplier<Begleiterwache.Rufwerte> werte;
    private final Sprache sprache;

    /** Der Stand fuer die Uebersicht [C9] - ohne Anschluss keiner (nur die Rufzeile). */
    private volatile Function<UUID, Optional<Pferdestand>> stand = wer -> Optional.empty();

    PferdBefehle(Begleiterwache wache, Supplier<Begleiterwache.Rufwerte> werte,
                 Sprache sprache) {
        if (wache == null || werte == null || sprache == null) {
            throw new IllegalArgumentException("/pferd braucht Wache, Rufwerte und Sprache");
        }
        this.wache = wache;
        this.werte = werte;
        this.sprache = sprache;
    }

    LiteralCommandNode<CommandSourceStack> pferd() {
        return Commands.literal("pferd")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> {
                    if (z.getSource().getExecutor() instanceof Player spieler) {
                        ueberblick(spieler.getUniqueId()).forEach(spieler::sendMessage);
                    }
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("rufen").executes(z -> {
                    if (z.getSource().getExecutor() instanceof Player spieler) {
                        rufe(spieler).forEach(spieler::sendMessage);
                    }
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("heim").executes(z -> {
                    if (z.getSource().getExecutor() instanceof Player spieler) {
                        heim(spieler).forEach(spieler::sendMessage);
                    }
                    return Command.SINGLE_SUCCESS;
                }))
                .build();
    }

    /** Schliesst den Stand fuer die Uebersicht an - einmal beim Start [C9]. */
    void gibStand(Function<UUID, Optional<Pferdestand>> quelle) {
        if (quelle != null) {
            this.stand = quelle;
        }
    }

    /** {@code /pferd} fuer einen Spieler: die Rufzeile, bei einem verletzten Pferd dazu der Tierarzt. */
    List<Component> ueberblick(UUID wer) {
        List<Component> zeilen = new java.util.ArrayList<>(ueberblick());
        if (stand.apply(wer).map(Pferdestand::istVerletzt).orElse(false)) {
            zeilen.addAll(sprache.bau(StallSatz.RUF_VERLETZT, 1L, Einsatz.keine()));
        }
        return zeilen;
    }

    /** Die eine Zeile ohne Zusatz - mit dem heutigen Preis. */
    List<Component> ueberblick() {
        long preis = werte.get().preis();
        return preis > 0L
                ? sprache.bau(StallSatz.RUF_UEBERBLICK, 1L, Einsatz.von("preis",
                        sprache.betrag(preis)))
                : sprache.bau(StallSatz.RUF_UEBERBLICK_FREI, 1L, Einsatz.keine());
    }

    /** {@code /pferd rufen} - die Antwort der Wache als Satz. */
    List<Component> rufe(Player spieler) {
        Begleiterwache.Rufantwort a = wache.rufe(spieler);
        return antwort(a);
    }

    /** Je Bescheid ein Satz - sichtbar fuer die Probe. */
    List<Component> antwort(Begleiterwache.Rufantwort a) {
        return switch (a.bescheid()) {
            case GERUFEN -> a.preis() > 0L
                    ? sprache.bau(StallSatz.RUF_GERUFEN, 1L, Einsatz.von("preis",
                            sprache.betrag(a.preis())))
                    : sprache.bau(StallSatz.RUF_GERUFEN_FREI, 1L, Einsatz.keine());
            case AUS -> sprache.bau(StallSatz.AUS, 1L, Einsatz.keine());
            case FALSCHE_WELT -> sprache.bau(StallSatz.RUF_WELT, 1L, Einsatz.keine());
            case WASSER -> sprache.bau(StallSatz.RUF_WASSER, 1L, Einsatz.keine());
            case FAHRZEUG -> sprache.bau(StallSatz.RUF_FAHRZEUG, 1L, Einsatz.keine());
            case RENNEN -> sprache.bau(StallSatz.RUF_RENNEN, 1L, Einsatz.keine());
            case WARTEN -> sprache.bau(StallSatz.RUF_WARTEN, 1L, Einsatz.von("sekunden",
                    Math.max(1L, (a.warten().toMillis() + 999L) / 1000L)));
            case KEIN_PFERD -> sprache.bau(StallSatz.KEIN_PFERD, 1L, Einsatz.keine());
            case VERLETZT -> sprache.bau(StallSatz.RUF_VERLETZT, 1L, Einsatz.keine());
            case ZU_WENIG_GELD -> sprache.bau(StallSatz.ZU_WENIG_GELD, 1L,
                    Einsatz.von("preis", sprache.betrag(a.preis())));
            case KEIN_PLATZ -> sprache.bau(StallSatz.RUF_KEIN_PLATZ, 1L, Einsatz.keine());
            case AUFSITZEN_GESCHEITERT -> sprache.bau(StallSatz.RUF_GESCHEITERT, 1L,
                    Einsatz.keine());
            case UNGEWISS -> sprache.bau(StallSatz.UNGEWISS, 1L, Einsatz.keine());
            case KAMPF -> sprache.bau(StallSatz.RUF_KAMPF, 1L, Einsatz.von("sekunden",
                    Math.max(1L, (a.warten().toMillis() + 999L) / 1000L)));
        };
    }

    /** Beim Tod des Begleiters [C9]: der Satz an den Besitzer. */
    List<Component> verletzt() {
        return sprache.bau(StallSatz.VERLETZT, 1L, Einsatz.keine());
    }

    /** {@code /pferd heim} - ohne Pferd draussen eine Absage. */
    List<Component> heim(Player spieler) {
        return wache.heim(spieler.getUniqueId(), Begleiterwache.Grund.BEFEHL)
                ? sprache.bau(StallSatz.RUF_HEIM, 1L, Einsatz.keine())
                : sprache.bau(StallSatz.RUF_HEIM_KEINS, 1L, Einsatz.keine());
    }
}
