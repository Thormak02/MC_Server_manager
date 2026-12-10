package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Mitgliedseinstellung;
import de.freimarken.kern.Mitgliedseinstellungsablage;
import de.freimarken.kern.Mitgliedswerte;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /mitglied} [09.12.2026, C12, Teil 8] - der eigene Stand (Stufe, Ende, Leihe,
 * Abzeichen, Tafel), {@code /mitglied abzeichen an|aus} und {@code /mitglied tafel an|aus}.
 * Die Tafel-Wahl wird gespeichert; ist eine {@link Tafelfrage} gegeben (gibTafel, A25),
 * zeichnet die Stiftertafel danach sofort neu, und ohne gelistete Stufe kommt der eigene
 * Satz statt "an". Nach dem Abzeichen-Schalter zeichnet der Kosmetikstand neu (derselbe Weg
 * wie nach einem Kauf). Die Konsole bekommt eine Absage.
 */
final class MitgliedBefehle {

    /** Wer {@code /mitglied} benutzen darf - jeder (plugin.yml, default true). */
    static final String RECHT = "freimarken.mitglied";

    private final Function<UUID, Optional<Mitgliedswerte.Stufe>> stufe;
    private final Function<UUID, Optional<String>> ende;
    private final Supplier<Mitgliedseinstellungsablage> ablage;
    private final Consumer<Player> neuzeichnen;
    private final Sprache sprache;
    private final Logger protokoll;
    /** Die Stiftertafel [A25, Pruefer 23] - {@code null}: der alte Weg (nur speichern). */
    private volatile Tafelfrage tafelfrage;

    /** Was {@code /mitglied} von der Stiftertafel braucht [A25, Pruefer 23]. */
    interface Tafelfrage {
        /** Ob der Spieler mit einer gelisteten Stufe auf der Tafel stuende. */
        boolean stuendeDrauf(UUID wer);

        /** Die Stufen der Tafel - fuer den Satz. */
        List<String> stufen();

        /** Sofort neu lesen und stellen. */
        void erneuere();
    }

    /**
     * @param stufe       die GELTENDE Stufe je Spieler (leer ohne)
     * @param ende        das Ende der Stufe als Datum (leer ohne)
     * @param ablage      die Mitgliedseinstellungen - beim Gebrauch gefragt (null: keine)
     * @param neuzeichnen {@link Kosmetikstand#erneuere} nach dem Abzeichen-Schalter
     */
    MitgliedBefehle(Function<UUID, Optional<Mitgliedswerte.Stufe>> stufe,
                    Function<UUID, Optional<String>> ende,
                    Supplier<Mitgliedseinstellungsablage> ablage, Consumer<Player> neuzeichnen,
                    Sprache sprache, Logger protokoll) {
        if (stufe == null || ende == null || ablage == null || neuzeichnen == null
                || sprache == null || protokoll == null) {
            throw new IllegalArgumentException("/mitglied braucht Stufe, Ende, Ablage,"
                    + " Neuzeichner, Sprache und Protokoll");
        }
        this.stufe = stufe;
        this.ende = ende;
        this.ablage = ablage;
        this.neuzeichnen = neuzeichnen;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /** Der EINE Setter [A25]: die Stiftertafel aus richteBahnCEin - {@code null} = ohne. */
    void gibTafel(Tafelfrage frage) {
        this.tafelfrage = frage;
    }

    LiteralCommandNode<CommandSourceStack> mitglied() {
        return Commands.literal("mitglied")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, spieler -> stand(spieler.getUniqueId())))
                .then(Commands.literal("abzeichen")
                        .executes(z -> antworte(z, spieler -> sprache.bau(
                                MitgliedSatz.HINWEIS_ABZEICHEN, 1L, Einsatz.keine())))
                        .then(Commands.literal("an")
                                .executes(z -> antworte(z, spieler -> abzeichen(spieler, true))))
                        .then(Commands.literal("aus")
                                .executes(z -> antworte(z, spieler -> abzeichen(spieler, false)))))
                .then(Commands.literal("tafel")
                        .executes(z -> antworte(z, spieler -> sprache.bau(
                                MitgliedSatz.HINWEIS_TAFEL, 1L, Einsatz.keine())))
                        .then(Commands.literal("an")
                                .executes(z -> antworte(z, spieler -> tafel(spieler, true))))
                        .then(Commands.literal("aus")
                                .executes(z -> antworte(z, spieler -> tafel(spieler, false)))))
                .build();
    }

    /** Nur ein Spieler hat eine Mitgliedschaft - die Konsole bekommt eine Absage. */
    private int antworte(CommandContext<CommandSourceStack> z,
                         Function<Player, List<Component>> was) {
        if (z.getSource().getExecutor() instanceof Player spieler) {
            was.apply(spieler).forEach(spieler::sendMessage);
        } else {
            sprache.bau(MitgliedSatz.NUR_SPIELER, 1L, Einsatz.keine())
                    .forEach(z.getSource().getSender()::sendMessage);
        }
        return Command.SINGLE_SUCCESS;
    }

    /** {@code /mitglied}: Stufe und Ende, die Leihe, Abzeichen und Tafel. */
    List<Component> stand(UUID wer) {
        List<Component> zeilen = new ArrayList<>();
        Optional<Mitgliedswerte.Stufe> gilt = stufe.apply(wer);
        if (gilt.isEmpty()) {
            zeilen.addAll(sprache.bau(MitgliedSatz.STAND_KEINE, 1L, Einsatz.keine()));
        } else {
            zeilen.addAll(sprache.bau(MitgliedSatz.STAND_STUFE, 1L,
                    Einsatz.von("stufe", gilt.get().name())
                            .mit("datum", ende.apply(wer).orElse("-"))));
            List<String> namen = new ArrayList<>();
            for (String posten : gilt.get().leihe()) {
                namen.add(sprache.wort(new Muenzname(posten), Einsatz.keine()));
            }
            zeilen.addAll(namen.isEmpty()
                    ? sprache.bau(MitgliedSatz.STAND_LEIHE_KEINE, 1L, Einsatz.keine())
                    : sprache.bau(MitgliedSatz.STAND_LEIHE, 1L,
                            Einsatz.von("leihe", String.join(", ", namen))));
        }
        Mitgliedseinstellung e = einstellung(wer);
        zeilen.addAll(sprache.bau(e.abzeichen() ? MitgliedSatz.STAND_ABZEICHEN_AN
                : MitgliedSatz.STAND_ABZEICHEN_AUS, 1L, Einsatz.keine()));
        zeilen.addAll(sprache.bau(e.tafel() ? MitgliedSatz.STAND_TAFEL_AN
                : MitgliedSatz.STAND_TAFEL_AUS, 1L, Einsatz.keine()));
        Tafelfrage frage = tafelfrage;
        if (e.tafel() && frage != null && !drauf(frage, wer)) {
            zeilen.addAll(ohneStufe(frage));
        }
        return zeilen;
    }

    /** {@code /mitglied abzeichen an|aus} - speichern, dann neu zeichnen. */
    List<Component> abzeichen(Player spieler, boolean an) {
        UUID wer = spieler.getUniqueId();
        if (!setze(wer, alt -> new Mitgliedseinstellung(wer, an, alt.tafel(),
                alt.erinnertAm()))) {
            return sprache.bau(MitgliedSatz.GESTOERT, 1L, Einsatz.keine());
        }
        neuzeichnen.accept(spieler);
        return sprache.bau(an ? MitgliedSatz.ABZEICHEN_AN : MitgliedSatz.ABZEICHEN_AUS, 1L,
                Einsatz.keine());
    }

    /**
     * {@code /mitglied tafel an|aus} - speichern; mit Stiftertafel [A25] danach sofort neu
     * stellen, und wer ohne gelistete Stufe zustimmt, hoert, wer auf der Tafel steht.
     */
    List<Component> tafel(Player spieler, boolean an) {
        UUID wer = spieler.getUniqueId();
        if (!setze(wer, alt -> new Mitgliedseinstellung(wer, alt.abzeichen(), an,
                alt.erinnertAm()))) {
            return sprache.bau(MitgliedSatz.GESTOERT, 1L, Einsatz.keine());
        }
        Tafelfrage frage = tafelfrage;
        if (frage != null) {
            try {
                frage.erneuere();
            } catch (RuntimeException gestoert) {
                protokoll.warning("/mitglied tafel: Stiftertafel nicht neu gestellt ("
                        + gestoert.getClass().getSimpleName() + ") - der Zeitgeber holt es"
                        + " nach.");
            }
            if (an && !drauf(frage, wer)) {
                return ohneStufe(frage);
            }
        }
        return sprache.bau(an ? MitgliedSatz.TAFEL_AN : MitgliedSatz.TAFEL_AUS, 1L,
                Einsatz.keine());
    }

    /** Die Frage an die Tafel - stoert sie, kein Zusatzsatz (lieber still als falsch). */
    private boolean drauf(Tafelfrage frage, UUID wer) {
        try {
            return frage.stuendeDrauf(wer);
        } catch (RuntimeException gestoert) {
            protokoll.warning("/mitglied: Stufe von " + wer + " fuer die Stiftertafel nicht"
                    + " lesbar (" + gestoert.getClass().getSimpleName() + ").");
            return true;
        }
    }

    private List<Component> ohneStufe(Tafelfrage frage) {
        return sprache.bau(StiftertafelSatz.OHNE_STUFE, 1L,
                Einsatz.von("stufen", String.join(", ", frage.stufen())));
    }

    /** Die Einstellung - ab Werk, wenn keine da ist oder die Ablage stoert. */
    private Mitgliedseinstellung einstellung(UUID wer) {
        Mitgliedseinstellungsablage a = ablage.get();
        if (a == null) {
            return Mitgliedseinstellung.abWerk(wer);
        }
        try {
            return a.lies(wer).orElse(Mitgliedseinstellung.abWerk(wer));
        } catch (RuntimeException gestoert) {
            protokoll.warning("/mitglied: Einstellung von " + wer + " nicht lesbar ("
                    + gestoert.getClass().getSimpleName() + ": " + gestoert.getMessage()
                    + ") - gezeigt wird ab Werk.");
            return Mitgliedseinstellung.abWerk(wer);
        }
    }

    /** Liest, aendert, setzt - {@code false}, wenn die Ablage fehlt oder stoert. */
    private boolean setze(UUID wer, UnaryOperator<Mitgliedseinstellung> aendern) {
        Mitgliedseinstellungsablage a = ablage.get();
        if (a == null) {
            return false;
        }
        try {
            a.setze(aendern.apply(a.lies(wer).orElse(Mitgliedseinstellung.abWerk(wer))));
            return true;
        } catch (RuntimeException gestoert) {
            protokoll.warning("/mitglied: Einstellung von " + wer + " nicht gespeichert ("
                    + gestoert.getClass().getSimpleName() + ": " + gestoert.getMessage()
                    + ").");
            return false;
        }
    }
}
