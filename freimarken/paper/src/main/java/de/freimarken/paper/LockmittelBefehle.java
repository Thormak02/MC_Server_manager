package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.Zug;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * {@code /lockmittel} [13.12.2026, Q45 G3] - der Rueckfall zum Lockmittel-Haendler (Figur
 * mit {@code menue: lockmittel}). Ohne Wort: die Preisliste im Chat. {@code /lockmittel
 * kaufen <art> <preis>}: der Kauf - der Ja-Knopf des Menues tippt genau das, gebucht wird
 * NUR hier (ein Weg fuer Figur und Befehl).
 *
 * <p>Reihenfolge wie jeder Kauf eines Gegenstands: Art und Preis (hat ein Neuladen den
 * Preis geaendert, bucht der Befehl nicht), PLATZ (ein freies Fach - ein Lockmittel stockt
 * keinen fremden Stapel auf), GELD ({@link Gegnerbuch#kaufeLockmittel}, ein Zug,
 * {@code GEGNER_LOCKMITTEL}), Lieferung. Der Preis steht in der PDC des Stuecks - die
 * Neustart-Erstattung zahlt genau ihn zurueck.
 */
final class LockmittelBefehle {

    /** Wer Lockmittel kaufen darf. Vorgabe: jeder. */
    static final String RECHT = "freimarken.lockmittel";

    private final Supplier<Gegnerwerte> werte;
    private final Supplier<Gegnerbuch> buch;
    private final Sprache sprache;
    private final Logger log;

    LockmittelBefehle(Supplier<Gegnerwerte> werte, Supplier<Gegnerbuch> buch, Sprache sprache,
                      Logger log) {
        this.werte = werte;
        this.buch = buch;
        this.sprache = sprache;
        this.log = log;
    }

    LiteralCommandNode<CommandSourceStack> lockmittel() {
        return Commands.literal("lockmittel")
                .requires(q -> q.getExecutor() instanceof Player
                        && q.getSender().hasPermission(RECHT))
                .executes(z -> {
                    liste(z.getSource().getExecutor());
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("kaufen")
                        .executes(z -> {
                            liste(z.getSource().getExecutor());
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("art", StringArgumentType.word())
                                .executes(z -> {
                                    liste(z.getSource().getExecutor());
                                    return Command.SINGLE_SUCCESS;
                                })
                                .then(Commands.argument("preis", LongArgumentType.longArg(1L))
                                        .executes(z -> {
                                            kaufe(z.getSource().getExecutor(),
                                                    StringArgumentType.getString(z, "art"),
                                                    LongArgumentType.getLong(z, "preis"));
                                            return Command.SINGLE_SUCCESS;
                                        }))))
                .build();
    }

    /** Die Preisliste: je Art mit Lockmittel eine Zeile. */
    void liste(Object wer) {
        if (!(wer instanceof Player p)) {
            return;
        }
        Gegnerwerte w = werte.get();
        boolean eine = false;
        for (Map.Entry<String, Gegnerwerte.Art> e : w.arten().entrySet()) {
            Gegnerwerte.Art art = e.getValue();
            if (!art.hatLockmittel()) {
                continue;
            }
            eine = true;
            sende(p, GegnerSatz.HAENDLER_ZEILE, Einsatz.von("name", art.lockmittelName())
                    .mit("gegner", art.anzeige()).mit("art", art.name())
                    .mit("preis", sprache.betrag(art.lockmittelPreis())));
        }
        sende(p, eine ? GegnerSatz.HAENDLER_HINWEIS : GegnerSatz.HAENDLER_LEER, Einsatz.keine());
    }

    /** Der Kauf - Art, Preis, Platz, Geld, Lieferung. */
    void kaufe(Object wer, String artname, long gesehen) {
        if (!(wer instanceof Player p)) {
            return;
        }
        Gegnerwerte.Art art = werte.get().arten().get(artname);
        Gegnerbuch b = buch.get();
        if (art == null || !art.hatLockmittel()) {
            sende(p, GegnerSatz.HAENDLER_UNBEKANNT, Einsatz.von("art", artname));
            return;
        }
        long preis = art.lockmittelPreis();
        if (gesehen != preis) {
            sende(p, GegnerSatz.HAENDLER_PREIS, Einsatz.von("preis", sprache.betrag(preis)));
            return;
        }
        Material grund = Material.matchMaterial(art.lockmittelGegenstand());
        if (b == null || grund == null || !grund.isItem()) {
            sende(p, GegnerSatz.HAENDLER_STOERUNG, Einsatz.keine());
            return;
        }
        if (p.getInventory().firstEmpty() < 0) {
            sende(p, GegnerSatz.HAENDLER_PLATZ, Einsatz.keine());
            return;
        }
        boolean bezahlt;
        try {
            bezahlt = b.kaufeLockmittel(p.getUniqueId(), preis);
        } catch (Zug.Ungewiss fehler) {
            log.log(Level.SEVERE, "Lockmittel: Kauf von " + art.name() + " fuer " + p.getName()
                    + " (" + p.getUniqueId() + ", Preis " + preis + ") - unklar, ob gebucht."
                    + " Bitte im Buch nachsehen und ggf. von Hand ausliefern.", fehler);
            sende(p, GegnerSatz.HAENDLER_UNGEWISS, Einsatz.keine());
            return;
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Lockmittel: Kauf gestoert (" + fehler.getClass()
                    .getSimpleName() + ") - nichts gebucht.", fehler);
            sende(p, GegnerSatz.HAENDLER_STOERUNG, Einsatz.keine());
            return;
        }
        if (!bezahlt) {
            sende(p, GegnerSatz.HAENDLER_GELD, Einsatz.von("preis", sprache.betrag(preis)));
            return;
        }
        ItemStack stueck = Gegnermarke.lockmittelStueck(grund, art.name(), art.lockmittelName(),
                preis);
        Map<Integer, ItemStack> rest = p.getInventory().addItem(stueck);
        if (!rest.isEmpty()) {
            // Nach der Platzfrage nicht zu erwarten - dann liegt es zu Fuessen, nie verloren.
            rest.values().forEach(s -> p.getWorld().dropItem(p.getLocation(), s));
            log.warning("Lockmittel: " + art.name() + " fuer " + p.getName()
                    + " passte trotz freiem Fach nicht - es liegt zu seinen Fuessen.");
        }
        sende(p, GegnerSatz.HAENDLER_GEKAUFT, Einsatz.von("name", art.lockmittelName())
                .mit("preis", sprache.betrag(preis)));
    }

    private void sende(Player p, Satz satz, Einsatz einsatz) {
        sprache.bau(satz, 1L, einsatz).forEach(p::sendMessage);
    }
}
