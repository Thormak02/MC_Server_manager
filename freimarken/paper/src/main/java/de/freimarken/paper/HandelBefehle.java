package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Handelswerte;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Spielerhandel;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * {@code /handel <spieler>} - fragen UND annehmen (Plan 7.3): Hat der Genannte selbst gefragt,
 * gehen beide Fenster auf.
 *
 * <p>Ohne eigenes Recht: Kein Rang, kein Recht und kein Ort beschraenkt den Handel (Plan 7.1).
 */
final class HandelBefehle {

    private final Anfragen anfragen;
    private final Supplier<Handelswerte> werte;
    private final Kasse kasse;
    private final Handelsfenster fenster;
    private final Sprache sprache;
    private final LongSupplier uhr;
    private final Logger protokoll;

    HandelBefehle(Anfragen anfragen, Supplier<Handelswerte> werte, Kasse kasse,
                  Handelsfenster fenster, Sprache sprache, LongSupplier uhr, Logger protokoll) {
        this.anfragen = anfragen;
        this.werte = werte;
        this.kasse = kasse;
        this.fenster = fenster;
        this.sprache = sprache;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    LiteralCommandNode<CommandSourceStack> handel() {
        return Commands.literal("handel")
                .requires(quelle -> quelle.getExecutor() instanceof Player)
                .executes(z -> {
                    sende((Player) z.getSource().getExecutor(), HandelSatz.GEBRAUCH,
                            Einsatz.keine());
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((z, bauer) -> AnfragenBefehle.schlageNamenVor(
                                z.getSource(), bauer))
                        .executes(z -> {
                            frage((Player) z.getSource().getExecutor(),
                                    StringArgumentType.getString(z, "spieler"));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    void frage(Player ich, String getippt) {
        Handelswerte jetztGilt = werte.get();
        if (!jetztGilt.an()) {
            sende(ich, HandelSatz.GESCHLOSSEN, Einsatz.keine());
            return;
        }
        // getPlayerExact: getPlayer raet den naechstbesten Namen.
        Player er = Bukkit.getPlayerExact(getippt);
        if (er == null || !ich.canSee(er)) {
            sende(ich, HandelSatz.NICHT_DA, Einsatz.von("name", getippt));
            return;
        }
        if (er.equals(ich)) {
            sende(ich, HandelSatz.MIT_DIR, Einsatz.keine());
            return;
        }
        Einsatz seinName = Einsatz.von("name", er.getName());
        if (!Handelsgepaeck.beisammen(ich, er, jetztGilt.reichweite())) {
            sende(ich, HandelSatz.ZU_WEIT, seinName);
            return;
        }
        if (Handelsfenster.offenBei(er).isPresent()) {
            sende(ich, HandelSatz.BESCHAEFTIGT, seinName);
            return;
        }
        // Vor dem Annehmen: Die Anfrage bleibt stehen.
        for (Player wer : List.of(er, ich)) {
            if (Handelsgepaeck.haendeVoll(wer)) {
                sende(ich, HandelSatz.HAENDE_VOLL, Einsatz.von("name", wer.getName()));
                return;
            }
        }
        if (!er.canSee(ich)) {
            sende(ich, HandelSatz.UNSICHTBAR, seinName);
            return;
        }
        long jetzt = uhr.getAsLong();
        if (anfragen.nimmVon(er.getUniqueId(), ich.getUniqueId(), jetzt)) {
            beginne(er, ich, jetztGilt, jetzt);
        } else if (anfragen.stellen(ich.getUniqueId(), er.getUniqueId(),
                Anfragen.Richtung.ZU_DIR, jetzt)) {
            sende(ich, HandelSatz.GEFRAGT,
                    seinName.mit("sekunden", jetztGilt.anfrageSekunden()));
            sende(er, HandelSatz.MOECHTE_HANDELN, Einsatz.von("name", ich.getName()));
        } else {
            sende(ich, HandelSatz.STEHT_NOCH, seinName);
        }
    }

    private void beginne(Player a, Player b, Handelswerte jetztGilt, long jetzt) {
        fenster.oeffne(new Spielerhandel<>(a.getUniqueId(), b.getUniqueId(),
                geldstand(a.getUniqueId(), b.getUniqueId()), jetztGilt.gebuehrProzent(),
                TimeUnit.SECONDS.toNanos(jetztGilt.sperreSekunden()), jetzt),
                a, b, jetztGilt.markTasten());
    }

    /** Einmal beim Oeffnen: Kein Klick im Fenster soll auf die Datenbank warten. */
    private Optional<Spielerhandel.Geldstand> geldstand(UUID a, UUID b) {
        try {
            return Optional.of(new Spielerhandel.Geldstand(kasse.guthaben(a),
                    kasse.guthaben(b)));
        } catch (RuntimeException | LinkageError fehler) {
            protokoll.log(Level.WARNING, "Im Handel wechselt gerade nur Ware den Besitzer, die"
                    + " Guthaben sind nicht zu lesen: " + fehler.getClass().getSimpleName(),
                    fehler);
            return Optional.empty();
        }
    }

    private void sende(Player an, HandelSatz satz, Einsatz werte) {
        sprache.sende(an, satz, werte);
    }
}
